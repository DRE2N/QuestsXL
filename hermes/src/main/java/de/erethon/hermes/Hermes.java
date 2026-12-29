package de.erethon.hermes;

import de.erethon.hecate.Hecate;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class Hermes extends JavaPlugin {

    private HermesRoleService roleService;
    private HermesGitExportService gitExportService;
    private HermesWebServer webServer;
    private InGameLink inGameLink;
    private WorldMap worldMap;
    private MapUpdates mapUpdates;
    private Insights insights;

    @Override
    public void onLoad() {
        ensureConfigDefaults();
        mapUpdates = new MapUpdates(this);
        mapUpdates.install();
    }

    @Override
    public void onEnable() {
        if (Hecate.getInstance() == null || Hecate.getInstance().getDatabaseManager() == null) {
            getLogger().warning("Hecate database is unavailable; Hermes is disabled for this startup.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        roleService = new HermesRoleService(this);
        try {
            roleService.ensureSchema().join();
        } catch (RuntimeException exception) {
            getLogger().warning("Hermes role schema is unavailable: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        gitExportService = new HermesGitExportService(this);
        mapUpdates.exportContent();
        getServer().getPluginManager().registerEvents(new HermesInGameContentListener(this), this);
        if (getServer().getPluginManager().isPluginEnabled("Ariadne")) {
            getServer().getPluginManager().registerEvents(new HermesDungeons.ChamberListener(this), this);
        }
        inGameLink = new InGameLink(this);
        getServer().getPluginManager().registerEvents(inGameLink, this);
        worldMap = new WorldMap(this);
        YamlConfiguration environment = YamlConfiguration.loadConfiguration(new File(getServer().getWorldContainer(), "environment.yml"));
        insights = new Insights(environment.getString("dbUrl"), environment.getString("dbUser"), environment.getString("dbPassword"), getLogger());
        getCommand("hermes").setExecutor(new HermesCommand(this));

        FileConfiguration config = getConfig();
        if (!config.getBoolean("enabled", false)) {
            getLogger().info("Hermes web authoring panel is disabled.");
            return;
        }
        startWebServer(config);
    }

    @Override
    public void onDisable() {
        if (webServer != null) {
            webServer.stop();
            webServer = null;
        }
        if (worldMap != null) worldMap.close();
        if (mapUpdates != null) mapUpdates.close();
        if (insights != null) insights.close();
    }

    public HermesRoleService getRoleService() {
        return roleService;
    }

    public HermesGitExportService getGitExportService() {
        return gitExportService;
    }

    InGameLink getInGameLink() {
        return inGameLink;
    }

    MapUpdates getMapUpdates() {
        return mapUpdates;
    }

    Insights getInsights() {
        return insights;
    }

    WorldMap getWorldMap() {
        return worldMap;
    }

    /** @return the address people open the editor at, without a slash at the end */
    String webUrl() {
        String configured = getConfig().getString("webUrl", "").trim();
        return configured.isEmpty() ? "http://127.0.0.1:" + getConfig().getInt("port", 8081) : configured.replaceFirst("/+$", "");
    }

    private void startWebServer(FileConfiguration config) {
        try {
            if (webServer != null) {
                webServer.stop();
            }
            String host = config.getString("host", "0.0.0.0");
            int port = config.getInt("port", 8081);
            webServer = new HermesWebServer(this, config);
            webServer.start(host, port);
        } catch (Exception e) {
            getLogger().warning("Failed to initialize Hermes web authoring panel: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void ensureConfigDefaults() {
        saveDefaultConfig();
        FileConfiguration config = getConfig();
        config.addDefault("enabled", false);
        config.addDefault("host", "0.0.0.0");
        config.addDefault("port", 8081);
        config.addDefault("webUrl", "");
        config.addDefault("allowLoopbackAuthoring", false);
        config.addDefault("debug.loginWithoutPassword", false);
        config.addDefault("debug.playerName", "");
        config.addDefault("staticPath", "");
        config.addDefault("maxModelUploadBytes", 26214400);
        config.addDefault("mapUpdates.world", "Erethon");
        config.addDefault("mapUpdates.tool", "");
        config.addDefault("mapUpdates.memory", "4g");
        config.addDefault("mapUpdates.exportMemory", "6g");
        config.addDefault("git.enabled", false);
        config.addDefault("git.repoUrl", "");
        config.addDefault("git.branch", "dev");
        config.addDefault("git.token", "");
        config.addDefault("git.authorName", "Hermes");
        config.addDefault("git.authorEmail", "hermes@erethon.de");
        config.addDefault("git.clonePath", "git-export");
        config.options().copyDefaults(true);
        saveConfig();
        reloadConfig();
    }
}
