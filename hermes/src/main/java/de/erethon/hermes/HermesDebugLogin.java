package de.erethon.hermes;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Opens Hermes as an admin without a login, for development on the own computer. It needs a server that only listens on
 * a loopback address, so that a copied config can't open a public one.
 */
final class HermesDebugLogin {

    private static final UUID NOBODY = new UUID(0, 0);

    private final boolean enabled;
    private final String playerName;

    private HermesDebugLogin(boolean enabled, String playerName) {
        this.enabled = enabled;
        this.playerName = playerName;
    }

    static HermesDebugLogin fromConfig(ConfigurationSection config, Logger logger) {
        boolean wanted = config.getBoolean("debug.loginWithoutPassword", false);
        boolean allowed = wanted && isLoopback(config.getString("host", "0.0.0.0"));
        if (allowed) {
            logger.warning("Hermes accepts everybody on this computer as an admin (debug.loginWithoutPassword).");
        } else if (wanted) {
            logger.severe("debug.loginWithoutPassword is ignored because Hermes listens on more than a loopback address.");
        }
        return new HermesDebugLogin(allowed, config.getString("debug.playerName", ""));
    }

    boolean isEnabled() {
        return enabled;
    }

    boolean accepts(InetSocketAddress visitor) {
        return enabled && visitor.getAddress() != null && visitor.getAddress().isLoopbackAddress();
    }

    HermesWebUser user() {
        Player player = playerName.isBlank() ? null : Bukkit.getPlayerExact(playerName);
        return player == null ? new HermesWebUser(NOBODY, playerName.isBlank() ? "Developer" : playerName, HermesWebRole.ADMIN)
                : new HermesWebUser(player.getUniqueId(), player.getName(), HermesWebRole.ADMIN);
    }

    private static boolean isLoopback(String host) {
        try {
            return host != null && !host.isBlank() && InetAddress.getByName(host).isLoopbackAddress();
        } catch (UnknownHostException exception) {
            return false;
        }
    }
}
