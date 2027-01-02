package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.web.WebAccountService;
import de.erethon.papyrus.telemetry.Telemetry;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import de.erethon.questsxl.livingworld.incident.IncidentDrafts;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.location.NamedLocationEntry;
import de.erethon.questsxl.location.NamedLocationRegistry;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.OutputStream;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.logging.Level;

public class HermesWebServer {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final long STATUS_NANOS = TimeUnit.SECONDS.toNanos(2);
    private static final int STATUS_TIMEOUT_SECONDS = 10;
    /** Far above any real content. Keeps a broken client from filling the memory of the game server. */
    private static final int MAX_JSON_BYTES = 64 * 1024 * 1024;

    /** @param modified when the file had this secret */
    private record SessionSecret(long modified, String secret) {}

    private final Hermes plugin;
    private final HermesContentService contentService;
    private final HermesModelFileService modelFileService;
    private final QxlComponentCatalogService catalogService;
    private final QxlAssetCatalogService assetCatalogService;
    private final BalanceSchemaService balanceSchemaService;
    private final HermesBalanceService balanceService;
    private IncidentPlaces incidentPlaces;
    private Rehearsals rehearsals;
    private final EventTelemetryService telemetryService = new EventTelemetryService();
    private final BalanceSnapshotPager balanceSnapshotPager;
    private final SpellbookHints spellbookHints;
    private final Path staticRoot;
    private final boolean allowLoopbackAuthoring;
    private final HermesReviewService reviewService;
    private final HermesDebugLogin debugLogin;
    private HttpServer server;
    private CompletableFuture<Map<String, Object>> serverStatus;
    private long serverStatusAt;
    private volatile SessionSecret sessionSecret;

    public HermesWebServer(Hermes plugin, ConfigurationSection config) {
        this.plugin = plugin;
        this.contentService = new HermesContentService(plugin);
        this.modelFileService = new HermesModelFileService(plugin, Math.max(1024L, config.getLong("maxModelUploadBytes", 26_214_400L)));
        this.catalogService = new QxlComponentCatalogService();
        this.assetCatalogService = new QxlAssetCatalogService();
        this.balanceSchemaService = new BalanceSchemaService(plugin);
        this.balanceService = new HermesBalanceService(plugin, contentService, balanceSchemaService);
        this.balanceSnapshotPager = new BalanceSnapshotPager(contentService, balanceSchemaService, balanceService);
        this.spellbookHints = new SpellbookHints(plugin);
        this.allowLoopbackAuthoring = config.getBoolean("allowLoopbackAuthoring", false);
        this.reviewService = new HermesReviewService(plugin, contentService, config);
        this.debugLogin = HermesDebugLogin.fromConfig(config, plugin.getLogger());
        String configuredStaticPath = config.getString("staticPath", "");
        String staticPath = configuredStaticPath == null || configuredStaticPath.isBlank()
                ? new java.io.File(plugin.getDataFolder(), "web").getAbsolutePath()
                : configuredStaticPath;
        this.staticRoot = Path.of(staticPath);
    }

    public void start(String host, int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(host, port), 64);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        plugin.getLogger().info("Hermes authoring panel listening on http://" + host + ":" + port);
    }

    public void stop() {
        if (server != null) {
            server.stop(2);
            server = null;
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/api/")) {
                if (changesFromAnotherSite(exchange)) {
                    sendJson(exchange, 403, Map.of("error", "This request came from another website."));
                    return;
                }
                handleApi(exchange, path);
                return;
            }
            handleStatic(exchange, path);
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, Map.of("error", e.getMessage()));
        } catch (Exception e) {
            plugin.getLogger().warning("Hermes web request failed: " + e.getMessage());
            e.printStackTrace();
            sendJson(exchange, 500, Map.of("error", "Internal server error"));
        }
    }

    /**
     * Browsers say where a request comes from, so that a page of another website can't change anything for somebody
     * who is logged in. Scripts and proxies don't send the header and are let through.
     */
    private static boolean changesFromAnotherSite(HttpExchange exchange) {
        String method = exchange.getRequestMethod();
        if (method.equalsIgnoreCase("GET") || method.equalsIgnoreCase("HEAD") || method.equalsIgnoreCase("OPTIONS")) {
            return false;
        }
        String site = exchange.getRequestHeaders().getFirst("Sec-Fetch-Site");
        return site != null && !site.equalsIgnoreCase("same-origin") && !site.equalsIgnoreCase("none");
    }

    private void handleApi(HttpExchange exchange, String path) throws IOException {
        if (path.equals("/api/health")) {
            requireMethod(exchange, "GET", () -> sendJson(exchange, 200, Map.of(
                    "service", "hermes",
                    "status", "ready"
            )));
            return;
        }
        if (path.equals("/api/auth/setup/start")) {
            requireMethod(exchange, "POST", () -> {
                JsonObject body = readJson(exchange);
                WebAccountService.SetupStartResult result = accountService().startSetup(requiredString(body, "playerName"), clientIp(exchange)).join();
                sendJson(exchange, result.success() ? 200 : 404, result);
            });
            return;
        }
        if (path.equals("/api/auth/setup/finish")) {
            requireMethod(exchange, "POST", () -> {
                JsonObject body = readJson(exchange);
                WebAccountService.LoginResult result = accountService().finishSetup(requiredString(body, "token"), requiredString(body, "password").toCharArray()).join();
                if (result.success()) {
                    setSessionCookie(exchange, result.sessionToken());
                }
                sendJson(exchange, result.success() ? 200 : 401, result);
            });
            return;
        }
        if (path.equals("/api/auth/login")) {
            requireMethod(exchange, "POST", () -> {
                JsonObject body = readJson(exchange);
                WebAccountService.LoginResult result = accountService().login(requiredString(body, "playerName"), requiredString(body, "password").toCharArray()).join();
                if (result.success()) {
                    setSessionCookie(exchange, result.sessionToken());
                }
                sendJson(exchange, result.success() ? 200 : 401, result);
            });
            return;
        }
        if (path.equals("/api/auth/logout")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> {
                accountService().logout(user.playerId()).join();
                clearSessionCookie(exchange);
                sendJson(exchange, 200, Map.of("success", true));
            });
            return;
        }
        if (path.equals("/api/me")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, userDto(user)));
            return;
        }
        if (path.equals("/api/server/status")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, serverStatus()));
            return;
        }
        if (path.equals("/api/catalog")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, catalogService.catalog()));
            return;
        }
        if (path.equals("/api/assets")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.catalog()));
            return;
        }
        if (path.equals("/api/assets/items")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.items()));
            return;
        }
        if (path.equals("/api/assets/mobs")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.mobs()));
            return;
        }
        if (path.equals("/api/assets/quests")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.quests()));
            return;
        }
        if (path.equals("/api/assets/events")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.events()));
            return;
        }
        if (path.equals("/api/assets/dialogues")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.dialogues()));
            return;
        }
        if (path.equals("/api/assets/hecate/classes")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.hecateClasses()));
            return;
        }
        if (path.equals("/api/assets/hecate/traitlines")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.hecateTraitlines()));
            return;
        }
        if (path.equals("/api/assets/spellbook/spells")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.spellbookSpells()));
            return;
        }
        if (path.equals("/api/assets/spellbook/traits")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.spellbookTraits()));
            return;
        }
        if (path.equals("/api/assets/spellbook/effects")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.spellbookEffects()));
            return;
        }
        if (path.equals("/api/assets/worlds")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.worlds()));
            return;
        }
        if (path.equals("/api/assets/materials")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.materials()));
            return;
        }
        if (path.equals("/api/assets/attributes")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, assetCatalogService.attributes()));
            return;
        }
        if (path.equals("/api/authoring/manifest")) {
            requireViewerOrLoopback(exchange, () -> sendJson(exchange, 200, authoringManifest()));
            return;
        }
        if (path.equals("/api/balance/catalog")) {
            requireMethod(exchange, "GET",
                    () -> requireViewerOrLoopback(exchange, () -> sendJson(exchange, 200, balanceService.catalog())));
            return;
        }
        if (path.equals("/api/spellbook/hints")) {
            requireMethod(exchange, "GET",
                    () -> requireViewerOrLoopback(exchange, () -> sendJson(exchange, 200, spellbookHints.hints())));
            return;
        }
        if (path.equals("/api/balance/snapshot")) {
            requireMethod(exchange, "GET", () -> requireViewerOrLoopback(exchange, () -> {
                Map<String, String> parameters = query(exchange);
                String profile = parameters.getOrDefault("profile", "");
                sendJson(exchange, 200, parameters.containsKey("limit")
                        ? balanceSnapshotPager.page(profile, parameters)
                        : balanceService.snapshot(profile));
            }));
            return;
        }
        if (path.equals("/api/balance/preview")) {
            requireMethod(exchange, "POST", () -> requireViewerOrLoopback(exchange, () -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, balanceService.preview(stringValue(body, "profile"), batchItems(body)));
            }));
            return;
        }
        if (path.equals("/api/telemetry/events")) {
            requireMethod(exchange, "GET", () -> requireViewerOrLoopback(exchange, () -> {
                int days;
                try {
                    days = Math.max(0, Integer.parseInt(query(exchange).getOrDefault("days", "30")));
                } catch (NumberFormatException exception) {
                    days = 30;
                }
                sendJson(exchange, 200, telemetryService.summary(days));
            }));
            return;
        }
        if (path.equals("/api/incidents")) {
            requireMethod(exchange, "GET", () -> requireViewerOrLoopback(exchange, () -> {
                var incidents = incidentManager();
                sendJson(exchange, 200, Map.of("recipes", incidents.recipes(), "diagnostics", incidents.diagnostics()));
            }));
            return;
        }
        if (path.equals("/api/incidents/preview")) {
            requireMethod(exchange, "POST", () -> requireViewerOrLoopback(exchange, () -> {
                JsonObject body = readJson(exchange);
                long seed;
                try {
                    seed = Long.parseLong(requiredString(body, "seed"));
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Seed must be a signed 64-bit integer.");
                }
                String center = optionalString(body, "center");
                sendJson(exchange, 200, incidentManager().preview(requiredString(body, "recipe"), seed,
                        center.isBlank() ? null : center));
            }));
            return;
        }
        if (path.equals("/api/locations/references")) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                String id = NamedLocation.requireValidId(query(exchange).getOrDefault("id", ""));
                sendJson(exchange, 200, contentService.locationUses(id));
            }));
            return;
        }
        if (path.equals("/api/locations")) {
            handleNamedLocations(exchange);
            return;
        }
        if (path.equals("/api/simulate")) {
            requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                JsonObject body = readJson(exchange);
                HermesContentType type = HermesContentType.byId(requiredString(body, "type"));
                Integer seed = optionalInt(body, "seed"), players = optionalInt(body, "players");
                var registry = QuestsXL.get().getMacroRegistry();
                sendJson(exchange, 200, ScriptSimulation.run(type, requiredString(body, "path"), optionalString(body, "yaml"),
                        players == null ? 3 : players, seed, registry == null ? Map.of() : registry.getTemplates(),
                        QuestsXL.get().getEventManager()::participationProfile));
            }));
            return;
        }
        if (path.equals("/api/events/run")) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                String id = NamedLocation.requireValidId(query(exchange).getOrDefault("id", ""));
                var future = new CompletableFuture<de.erethon.questsxl.livingworld.EventRunTrace.Snapshot>();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        var manager = QuestsXL.get().getEventManager();
                        var event = manager == null ? null : manager.getByID(id);
                        future.complete(event != null ? event.inspectRun() : manager == null || manager.getIncidentManager() == null ? null : manager.getIncidentManager().finished(id));
                    } catch (RuntimeException exception) {
                        future.completeExceptionally(exception);
                    }
                });
                var snapshot = future.orTimeout(3, TimeUnit.SECONDS).join();
                if (snapshot == null) sendJson(exchange, 404, Map.of("error", "This event is not loaded on the server."));
                else sendJson(exchange, 200, snapshot);
            }));
            return;
        }
        if (path.equals("/api/events/test")) {
            requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String id = requiredString(body, "id");
                if (exchange.getRequestMethod().equalsIgnoreCase("DELETE")) {
                    plugin.getInGameLink().stopTest(id);
                    sendJson(exchange, 200, Map.of("success", true));
                } else {
                    sendJson(exchange, 200, plugin.getInGameLink().startTest(user, id));
                }
            });
            return;
        }
        if (path.startsWith("/api/dungeons/")) {
            handleDungeonApi(exchange, path.substring("/api/dungeons/".length()));
            return;
        }
        if (path.startsWith("/api/world/")) {
            handleWorldApi(exchange, path.substring("/api/world/".length()));
            return;
        }
        if (path.startsWith("/api/insights/")) {
            handleInsightsApi(exchange, path.substring("/api/insights/".length()));
            return;
        }
        if (path.startsWith("/api/map-updates/")) {
            handleMapUpdateApi(exchange, path.substring("/api/map-updates/".length()));
            return;
        }
        if (path.startsWith("/api/ingame/")) {
            handleInGameApi(exchange, path.substring("/api/ingame/".length()));
            return;
        }
        if (path.equals("/api/drafts")) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.listDrafts())));
            return;
        }
        if (path.equals("/api/content/types")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.listTypes()));
            return;
        }
        if (path.equals("/api/content/index")) {
            requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.index()));
            return;
        }
        if (path.equals("/api/content/batch/validate")) {
            requireMethod(exchange, "POST", () -> requireViewerOrLoopback(exchange, () -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, contentService.validateBatch(batchItems(body)));
            }));
            return;
        }
        if (path.equals("/api/content/batch/publish")) {
            requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                List<Map<String, String>> items = batchItems(body);
                Map<String, Object> result = contentService.publishBundle(name(user), items).join();
                if (result.containsKey("bundle")) announce(user, items.stream().map(item -> item.get("path")).toList());
                sendJson(exchange, 200, result);
            }));
            return;
        }
        if (path.startsWith("/api/authoring/")) {
            handleAuthoringApi(exchange, path.substring("/api/authoring/".length()));
            return;
        }
        if (path.startsWith("/api/review")) {
            handleReviewApi(exchange, path.substring("/api/review".length()));
            return;
        }
        if (path.startsWith("/api/content/")) {
            handleContentApi(exchange, path.substring("/api/content/".length()));
            return;
        }
        if (path.startsWith("/api/files/")) {
            handleFileApi(exchange, path.substring("/api/files/".length()));
            return;
        }
        if (path.startsWith("/api/git")) {
            handleGitApi(exchange, path.substring("/api/git".length()));
            return;
        }
        if (path.equals("/api/users")) {
            requireUser(exchange, HermesWebRole.ADMIN, user -> sendJson(exchange, 200, plugin.getRoleService().listWebUsers().join().stream().map(this::userDto).toList()));
            return;
        }
        if (path.equals("/api/users/role")) {
            requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user -> {
                JsonObject body = readJson(exchange);
                UUID playerId = UUID.fromString(requiredString(body, "playerId"));
                HermesWebRole role = HermesWebRole.fromDatabase(requiredString(body, "role"));
                sendJson(exchange, 200, userDto(plugin.getRoleService().setWebRole(playerId, role).join()));
            }));
            return;
        }
        sendJson(exchange, 404, Map.of("error", "Not found"));
    }

    private Map<String, Object> authoringManifest() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schemaVersion", 2);
        result.put("contentTypes", contentService.listTypes());
        result.put("components", catalogService.catalog());
        result.put("assets", assetCatalogService.catalog());
        result.put("namedLocations", namedLocationDtos(""));
        result.put("capabilities", Map.of(
                "readContent", true,
                "validateSingle", true,
                "validateBundle", true,
                "saveDraft", true,
                "balanceSnapshots", true,
                "balancePreview", true,
                "manageNamedLocations", true,
                "namedLocationStorageAvailable", namedLocationRegistry() != null,
                "publishRequiresEditor", true,
                "draftOnlyByDefault", true
        ));
        Map<String, String> routes = new LinkedHashMap<>();
        routes.put("health", "/api/health");
        routes.put("contentTypes", "/api/content/types");
        routes.put("read", "/api/content/{type}/read?path={path}");
        routes.put("validate", "/api/content/{type}/validate");
        routes.put("validateBundle", "/api/content/batch/validate");
        routes.put("draft", "/api/content/{type}/draft");
        routes.put("publish", "/api/content/{type}/publish");
        routes.put("publishBundle", "/api/content/batch/publish");
        routes.put("namedLocations", "/api/locations");
        routes.put("balanceCatalog", "/api/balance/catalog");
        routes.put("spellbookHints", "/api/spellbook/hints");
        routes.put("balanceSnapshot", "/api/balance/snapshot?profile={profile}");
        routes.put("balancePreview", "/api/balance/preview");
        routes.put("incidents", "/api/incidents");
        routes.put("incidentPreview", "/api/incidents/preview");
        result.put("routes", routes);
        return result;
    }

    private void handleInsightsApi(HttpExchange exchange, String name) throws IOException {
        if (name.equals("terrain")) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                Path terrain = plugin.getWorldMap().terrain();
                if (terrain == null) {
                    sendJson(exchange, 404, Map.of("error", "Atlas has not drawn the world yet."));
                    return;
                }
                exchange.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
                sendBytes(exchange, 200, "application/octet-stream", Files.readAllBytes(terrain));
            }));
            return;
        }
        if (name.equals("chamber")) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                int number = wholeNumber(query(exchange), "number");
                plugin.getInsights().read(Insights.RUN, Insights.Filter.read(Map.of("name", query(exchange).getOrDefault("name", ""))))
                        .thenApply(json -> json.equals("null") ? null : HermesDungeons.picture(JsonParser.parseString(json).getAsJsonObject(), number, plugin.getWorldMap()))
                        .whenComplete((image, exception) -> answer(exchange, () -> {
                            if (exception != null) plugin.getLogger().log(Level.WARNING, "Could not draw a chamber", exception);
                            if (image == null) {
                                sendJson(exchange, 404, Map.of("error", "There is no picture of this chamber."));
                                return;
                            }
                            exchange.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
                            sendBytes(exchange, 200, "image/png", image);
                        }));
            }));
            return;
        }
        if (!Insights.knows(name)) {
            sendJson(exchange, 404, Map.of("error", "Not found"));
            return;
        }
        requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> plugin.getInsights()
                .read(name, Insights.Filter.read(query(exchange)))
                .thenApply(json -> forRole(name, json, user, query(exchange).getOrDefault("name", "")))
                // The database may take a while, so it must not keep the threads of the web server.
                .whenComplete((json, exception) -> answer(exchange, () -> {
                    if (exception == null) {
                        exchange.getResponseHeaders().set("Cache-Control", "private, no-store");
                        sendBytes(exchange, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
                    } else if (Insights.isMissing(exception)) {
                        sendJson(exchange, 404, Map.of("error", "Argus has not recorded anything on this server."));
                    } else {
                        plugin.getLogger().log(Level.WARNING, "Could not read the insights " + name, exception);
                        sendJson(exchange, 503, Map.of("error", "The database does not answer."));
                    }
                }))));
    }

    /** Only admins see what single players did, and it is noted who looked at it. */
    private String forRole(String name, String json, HermesWebUser user, String run) {
        if (!name.equals(Insights.RUNS) && !name.equals(Insights.RUN)) return json;
        if (!user.role().canAdmin()) return Insights.withoutNames(json);
        if (name.equals(Insights.RUN) && !json.equals("null")) plugin.getLogger().info(user.playerName() + " looks at the dungeon run " + run);
        return json;
    }

    private void handleMapUpdateApi(HttpExchange exchange, String path) throws IOException {
        MapUpdates updates = plugin.getMapUpdates();
        Map<String, String> query = query(exchange);
        switch (path) {
            case "status" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, updates.status())));
            case "regions" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, updates.regions())));
            case "result" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user ->
                    sendBytes(exchange, 200, "application/json; charset=utf-8", Files.readAllBytes(updates.result(query.get("id"))))));
            case "picture" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user ->
                    sendBytes(exchange, 200, "image/png", Files.readAllBytes(updates.picture(query.get("id"), query.getOrDefault("name", ""))))));
            case "upload" -> requireMethod(exchange, "PUT", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> sendJson(exchange, 200, Map.of("received",
                    updates.upload(query.get("name"), Long.parseLong(query.getOrDefault("offset", "")), Long.parseLong(query.getOrDefault("total", "")),
                            exchange.getRequestBody(), user.playerName())))));
            case "start" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                List<String> regions = new ArrayList<>();
                if (body.has("regions")) body.getAsJsonArray("regions").forEach(region -> regions.add(region.getAsString()));
                List<MapUpdateStore.Zone> zones = new ArrayList<>();
                if (body.has("zones")) body.getAsJsonArray("zones").forEach(zone -> zones.add(GSON.fromJson(zone, MapUpdateStore.Zone.class)));
                sendJson(exchange, 200, updates.start(optionalString(body, "id"), regions, optionalString(body, "newMap"), zones, user.playerName()));
            }));
            case "delete" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                updates.delete(requiredString(readJson(exchange), "id"));
                sendJson(exchange, 200, Map.of("success", true));
            }));
            case "schedule", "unschedule", "undo", "keep", "origin", "delete-map" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user -> {
                JsonObject body = readJson(exchange);
                switch (path) {
                    case "schedule", "unschedule" -> updates.schedule(requiredString(body, "id"), path.equals("schedule"), user.playerName());
                    case "undo", "keep" -> updates.scheduleUndo(requiredString(body, "id"), path.equals("undo"), user.playerName());
                    case "origin" -> updates.setOrigin(requiredString(body, "map"));
                    default -> updates.deleteMap(requiredString(body, "map"));
                }
                sendJson(exchange, 200, Map.of("success", true));
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private void handleWorldApi(HttpExchange exchange, String path) throws IOException {
        Map<String, String> query = query(exchange);
        String world = query.getOrDefault("world", "Erethon");
        Integer top = query.containsKey("top") ? Integer.valueOf(wholeNumber(query, "top")) : null;
        switch (path) {
            case "tile" -> requireUser(exchange, HermesWebRole.VIEWER, user -> plugin.getWorldMap()
                    .tile(world, wholeNumber(query, "x"), wholeNumber(query, "z"), top, query.containsKey("fresh"))
                    // Drawing takes a while, so it must not keep the threads of the web server.
                    .whenComplete((image, exception) -> answer(exchange, () -> {
                        if (exception != null) {
                            sendJson(exchange, 500, Map.of("error", "This part of the map could not be drawn."));
                            return;
                        }
                        exchange.getResponseHeaders().set("Cache-Control", "private, max-age=300");
                        sendBytes(exchange, 200, "image/png", image);
                    })));
            case "ground" -> requireUser(exchange, HermesWebRole.VIEWER, user -> plugin.getWorldMap()
                    .ground(world, wholeNumber(query, "x"), wholeNumber(query, "z"), top)
                    .whenComplete((y, exception) -> answer(exchange, () -> {
                        if (y == null) sendJson(exchange, 404, Map.of("error", "There is no ground here."));
                        else sendJson(exchange, 200, Map.of("y", y));
                    })));
            case "block" -> requireUser(exchange, HermesWebRole.VIEWER, user -> plugin.getWorldMap()
                    .block(world, wholeNumber(query, "x"), wholeNumber(query, "y"), wholeNumber(query, "z"))
                    .whenComplete((block, exception) -> answer(exchange, () -> {
                        if (block == null) sendJson(exchange, 404, Map.of("error", "This part of the world does not exist."));
                        else sendJson(exchange, 200, block);
                    })));
            case "dots" -> requireUser(exchange, HermesWebRole.EDITOR, user -> sendJson(exchange, 200, plugin.getInGameLink().dots(user, world,
                    wholeNumber(query, "x"), wholeNumber(query, "z"), Math.clamp(wholeNumber(query, "radius"), 1, 1024), query.getOrDefault("event", ""))));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private void handleDungeonApi(HttpExchange exchange, String path) throws IOException {
        switch (path) {
            case "chambers" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user ->
                    sendJson(exchange, 200, HermesDungeons.chambers())));
            case "example" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                JsonObject body = readJson(exchange);
                String yaml = requiredString(body, "yaml");
                Integer seed = optionalInt(body, "seed"), players = optionalInt(body, "players"), level = optionalInt(body, "level");
                sendJson(exchange, 200, HermesDungeons.example("example", yaml, seed == null ? 1 : seed, players == null ? 4 : players, level == null ? 0 : level));
            }));
            case "play" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                Integer level = optionalInt(body, "level"), seed = optionalInt(body, "seed"), chamber = optionalInt(body, "chamber");
                plugin.getInGameLink().playDungeon(user, requiredString(body, "id"), requiredString(body, "yaml"), seed == null ? 1 : seed, level == null ? 0 : level, chamber == null ? 0 : chamber);
                sendJson(exchange, 200, Map.of("success", true));
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private void handleInGameApi(HttpExchange exchange, String path) throws IOException {
        InGameLink link = plugin.getInGameLink();
        switch (path) {
            case "status" -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, Map.of("online", link.isOnline(user))));
            case "position" -> requireUser(exchange, HermesWebRole.AUTHOR, user -> sendJson(exchange, 200, link.position(user)));
            case "teleport" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                link.teleport(user, new InGameLink.Place(requiredString(body, "world"), requiredDouble(body, "x"), requiredDouble(body, "y"),
                        requiredDouble(body, "z"), 0, 0));
                sendJson(exchange, 200, Map.of("success", true));
            }));
            case "pick" -> requireUser(exchange, HermesWebRole.AUTHOR, user -> {
                if (exchange.getRequestMethod().equalsIgnoreCase("DELETE")) {
                    link.cancelPick(user);
                    sendJson(exchange, 200, Map.of("success", true));
                    return;
                }
                link.pick(user).whenComplete((place, exception) -> answer(exchange, () -> {
                    if (place == null) sendJson(exchange, 408, Map.of("error", "No block was clicked."));
                    else sendJson(exchange, 200, place);
                }));
            });
            case "show" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.AUTHOR, user -> {
                JsonObject body = readJson(exchange);
                List<InGameLink.Marker> markers = new ArrayList<>();
                body.getAsJsonArray("places").forEach(place -> markers.add(new InGameLink.Marker(requiredString(place.getAsJsonObject(), "label"),
                        requiredDouble(place.getAsJsonObject(), "x"), requiredDouble(place.getAsJsonObject(), "y"), requiredDouble(place.getAsJsonObject(), "z"))));
                link.show(user, requiredString(body, "world"), markers);
                sendJson(exchange, 200, Map.of("success", true));
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    /** Answers from another thread, where nobody handles a visitor who is already gone. */
    private void answer(HttpExchange exchange, ThrowingRunnable response) {
        try {
            response.run();
        } catch (IOException gone) {
            exchange.close();
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Hermes web request failed: " + exception.getMessage());
            exchange.close();
        }
    }

    private static int wholeNumber(Map<String, String> query, String key) {
        try {
            return Integer.parseInt(query.getOrDefault(key, ""));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("'" + key + "' must be a whole number.");
        }
    }

    private void handleNamedLocations(HttpExchange exchange) throws IOException {
        switch (exchange.getRequestMethod().toUpperCase(java.util.Locale.ROOT)) {
            case "GET" -> requireViewerOrLoopback(exchange, () -> {
                String prefix = query(exchange).getOrDefault("prefix", "");
                sendJson(exchange, 200, namedLocationDtos(prefix));
            });
            case "POST" -> requireEditorOrLoopback(exchange, actor -> {
                NamedLocationRegistry registry = namedLocationRegistry();
                if (registry == null) {
                    sendJson(exchange, 503, Map.of("error", "QuestsXL named-location storage is not available."));
                    return;
                }
                JsonObject body = readJson(exchange);
                NamedLocation location = new NamedLocation(
                        requiredString(body, "id"),
                        requiredString(body, "world"),
                        requiredDouble(body, "x"),
                        requiredDouble(body, "y"),
                        requiredDouble(body, "z"),
                        optionalFloat(body, "yaw"),
                        optionalFloat(body, "pitch"),
                        optionalString(body, "description"),
                        actor,
                        System.currentTimeMillis()
                );
                NamedLocation saved = registry.save(location);
                sendJson(exchange, 200, namedLocationDto(saved));
            });
            case "DELETE" -> requireEditorOrLoopback(exchange, actor -> {
                NamedLocationRegistry registry = namedLocationRegistry();
                if (registry == null) {
                    sendJson(exchange, 503, Map.of("error", "QuestsXL named-location storage is not available."));
                    return;
                }
                String id = query(exchange).getOrDefault("id", "");
                if (id.isBlank()) {
                    throw new IllegalArgumentException("Missing id");
                }
                boolean deleted = registry.delete(id);
                sendJson(exchange, deleted ? 200 : 404, Map.of("success", deleted, "id", id));
            });
            default -> sendJson(exchange, 405, Map.of("error", "Method not allowed"));
        }
    }

    private IncidentManager incidentManager() {
        QuestsXL quests = QuestsXL.get();
        if (quests == null || quests.getEventManager() == null) {
            throw new IllegalStateException("QuestsXL incidents are unavailable.");
        }
        return quests.getEventManager().getIncidentManager();
    }

    private List<Map<String, Object>> namedLocationDtos(String prefix) {
        NamedLocationRegistry registry = namedLocationRegistry();
        if (registry == null) {
            return List.of();
        }
        String normalized = prefix == null ? "" : prefix.trim().toLowerCase(java.util.Locale.ROOT);
        return registry.getEntries().stream()
                .filter(location -> location.id().toLowerCase(java.util.Locale.ROOT).startsWith(normalized))
                .map(this::namedLocationDto)
                .toList();
    }

    private NamedLocationRegistry namedLocationRegistry() {
        QuestsXL questsXL = QuestsXL.get();
        return questsXL == null ? null : questsXL.getNamedLocationRegistry();
    }

    private Map<String, Object> namedLocationDto(NamedLocation location) {
        return namedLocationDto(new NamedLocationEntry(location.id(), location));
    }

    private Map<String, Object> namedLocationDto(NamedLocationEntry entry) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", entry.id());
        dto.put("set", entry.isSet());
        entry.resolved().ifPresent(location -> {
            dto.put("world", location.world());
            dto.put("x", location.x());
            dto.put("y", location.y());
            dto.put("z", location.z());
            dto.put("yaw", location.yaw());
            dto.put("pitch", location.pitch());
            dto.put("description", location.description());
            dto.put("updatedBy", location.updatedBy());
            dto.put("updatedAt", location.updatedAt());
        });
        dto.put("yaml", "ref: " + entry.id());
        return dto;
    }

    private static List<Map<String, String>> batchItems(JsonObject body) {
        JsonArray rawItems = body.has("items") && body.get("items").isJsonArray()
                ? body.getAsJsonArray("items") : new JsonArray();
        return rawItems.asList().stream()
                .filter(element -> element.isJsonObject())
                .map(element -> {
                    JsonObject item = element.getAsJsonObject();
                    Map<String, String> result = new LinkedHashMap<>();
                    result.put("type", stringValue(item, "type"));
                    result.put("path", stringValue(item, "path"));
                    result.put("yaml", stringValue(item, "yaml"));
                    for (String version : List.of("baseVersion", "draftVersion")) {
                        String value = presentString(item, version);
                        if (value != null) result.put(version, value);
                    }
                    return result;
                })
                .toList();
    }

    /** @return null if the key is missing, which is something else than an empty text */
    private static String presentString(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    private void handleGitApi(HttpExchange exchange, String relative) throws IOException {
        String action = relative == null || relative.isBlank() ? "/status" : relative;
        switch (action) {
            case "/status" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user ->
                    sendJson(exchange, 200, plugin.getGitExportService().refresh(false).join())));
            case "/refresh" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user ->
                    sendJson(exchange, 200, plugin.getGitExportService().refresh(true).join())));
            case "/push" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String commitMessage = body.has("commitMessage") && !body.get("commitMessage").isJsonNull()
                        ? body.get("commitMessage").getAsString()
                        : "";
                sendJson(exchange, 200, plugin.getGitExportService().push(commitMessage, user.playerName()).join());
            }));
            case "/pull/preview" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user ->
                    sendJson(exchange, 200, plugin.getGitExportService().previewPull().join())));
            case "/pull" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user -> {
                JsonObject body = readJson(exchange);
                boolean replaceUnsaved = body.has("replaceUnsaved") && body.get("replaceUnsaved").getAsBoolean();
                sendJson(exchange, 200, reloadPulledContent(plugin.getGitExportService().pullToServer(replaceUnsaved).join()));
            }));
            case "/pull/undo" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user ->
                    sendJson(exchange, 200, reloadPulledContent(plugin.getGitExportService().undoPull().join()))));
            case "/clear" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user ->
                    sendJson(exchange, 200, plugin.getGitExportService().clearQueue())));
            case "/config" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.ADMIN, user -> {
                JsonObject body = readJson(exchange);
                Map<String, String> values = new HashMap<>();
                for (String key : List.of("enabled", "repoUrl", "branch", "token", "authorName", "authorEmail", "clonePath")) {
                    if (body.has(key) && !body.get(key).isJsonNull()) {
                        values.put(key, body.get(key).getAsString());
                    }
                }
                sendJson(exchange, 200, plugin.getGitExportService().updateConfig(values));
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private Map<String, Object> reloadPulledContent(Map<String, Object> pulled) {
        Map<String, Object> result = new HashMap<>(pulled);
        if (!((List<?>) result.getOrDefault("errors", List.of())).isEmpty()) return result;
        List<Map<String, Object>> warnings = new java.util.ArrayList<>(contentService.reloadAfterGitPull().join());
        Map<String, Object> modelReload = modelFileService.reload().join();
        warnings.addAll((List<Map<String, Object>>) modelReload.getOrDefault("errors", List.of()));
        result.put("warnings", warnings);
        return result;
    }

    private Map<String, Object> serverStatus() {
        if (Bukkit.isPrimaryThread()) {
            return collectServerStatus();
        }
        return requestServerStatus().copy().orTimeout(STATUS_TIMEOUT_SECONDS, TimeUnit.SECONDS).join();
    }

    /** Every open dashboard asks again and again, so they share one answer from the main thread. */
    private synchronized CompletableFuture<Map<String, Object>> requestServerStatus() {
        if (serverStatus != null && (!serverStatus.isDone() || System.nanoTime() - serverStatusAt < STATUS_NANOS)) {
            return serverStatus;
        }
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                future.complete(collectServerStatus());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });
        serverStatus = future;
        serverStatusAt = System.nanoTime();
        return future;
    }

    private Map<String, Object> collectServerStatus() {
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        long usedMemory = memory.getHeapMemoryUsage().getUsed();
        long maxMemory = memory.getHeapMemoryUsage().getMax();
        Map<String, Object> status = new HashMap<>();
        status.put("name", Bukkit.getServer().getName());
        status.put("version", Bukkit.getServer().getVersion());
        status.put("bukkitVersion", Bukkit.getBukkitVersion());
        status.put("onlinePlayers", Bukkit.getOnlinePlayers().size());
        status.put("maxPlayers", Bukkit.getMaxPlayers());
        status.put("worlds", Bukkit.getWorlds().stream().map(world -> Map.of(
                "name", world.getName(),
                "players", world.getPlayers().size(),
                "loadedChunks", world.getChunkCount(),
                "entities", world.getEntityCount()
        )).toList());
        status.put("tps", doubleArrayInvoke(Bukkit.getServer(), "getTPS"));
        status.put("mspt", doubleInvoke(Bukkit.getServer(), "getAverageTickTime"));
        status.put("memoryUsed", usedMemory);
        status.put("memoryMax", maxMemory);
        status.put("uptimeMs", ManagementFactory.getRuntimeMXBean().getUptime());
        return status;
    }

    private double[] doubleArrayInvoke(Object target, String methodName) {
        try {
            Object value = target.getClass().getMethod(methodName).invoke(target);
            if (value instanceof double[] values) {
                return values;
            }
        } catch (Throwable ignored) {
        }
        return new double[0];
    }

    private double doubleInvoke(Object target, String methodName) {
        try {
            Object value = target.getClass().getMethod(methodName).invoke(target);
            if (value instanceof Number number) {
                return number.doubleValue();
            }
        } catch (Throwable ignored) {
        }
        return 0.0;
    }

    private void handleContentApi(HttpExchange exchange, String relative) throws IOException {
        String[] parts = relative.split("/", 2);
        HermesContentType type = HermesContentType.byId(parts[0]);
        String action = parts.length > 1 ? parts[1] : "";
        if (action.isBlank()) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.listItems(type))));
            return;
        }
        switch (action) {
            case "read" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.readForEditing(type, query(exchange).getOrDefault("path", "")))));
            case "draft" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, contentService.saveDraft(type, requiredString(body, "path"), stringValue(body, "yaml"),
                        user.playerName(), presentString(body, "baseVersion"), presentString(body, "draftVersion")));
            }));
            case "discard" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, contentService.discardDraft(type, requiredString(body, "path"), presentString(body, "draftVersion")));
            }));
            case "validate" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, contentService.validate(type, requiredString(body, "path"), stringValue(body, "yaml")));
            }));
            case "publish" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String itemPath = requiredString(body, "path");
                Map<String, Object> result = contentService.publish(type, itemPath, stringValue(body, "yaml")).join();
                announce(user, List.of(itemPath));
                sendJson(exchange, 200, result);
            }));
            case "delete" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String itemPath = requiredString(body, "path");
                Map<String, Object> result = contentService.delete(type, itemPath).join();
                announce(user, List.of(itemPath));
                sendJson(exchange, 200, result);
            }));
            case "move" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String itemPath = requiredString(body, "path");
                String nextPath = requiredString(body, "nextPath");
                Map<String, Object> result = contentService.move(type, itemPath, nextPath).join();
                announce(user, List.of(itemPath, nextPath));
                sendJson(exchange, 200, result);
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    /** Lets the collection of balancing data know that content may have changed. It compares the files itself. */
    private static void announce(HermesWebUser user, List<String> paths) {
        Telemetry.contentPublished(name(user), paths);
    }

    private static String name(HermesWebUser user) {
        return user.playerName() == null ? "Hermes" : user.playerName();
    }

    /** What a draft would be like for players, and what publishing it means. */
    private void handleAuthoringApi(HttpExchange exchange, String action) throws IOException {
        switch (action) {
            case "journeys" -> readDraft(exchange, (user, body) -> {
                int players = players(body);
                return draft(body, players).journeys(players);
            });
            case "receipt" -> readDraft(exchange, (user, body) -> {
                int players = players(body);
                return PayoutReceipt.of(draft(body, players), level(body), players, new LivePrices());
            });
            case "matches" -> readDraft(exchange, (user, body) -> contentService.eventMatches(HermesContentType.byId(requiredString(body, "type")), requiredString(body, "path"), stringValue(body, "yaml")));
            case "uses" -> readDraft(exchange, (user, body) -> contentService.usesOf(HermesContentType.byId(requiredString(body, "type")), requiredString(body, "path"), stringValue(body, "yaml")));
            case "check" -> readDraft(exchange, (user, body) -> contentService.checkBundle(batchItems(body)));
            case "progress" -> readDraft(exchange, (user, body) -> contentService.runningProgress(batchItems(body), 4));
            case "places" -> readDraft(exchange, (user, body) -> places().preview(IncidentDrafts.read(stringValue(body, "yaml"), patterns(body)), requiredString(body, "recipe"),
                    seed(body), Math.clamp(Objects.requireNonNullElse(optionalInt(body, "count"), 12), 1, 40)));
            case "routes" -> readDraft(exchange, (user, body) -> {
                int x = (int) Math.floor(requiredDouble(body, "x")), z = (int) Math.floor(requiredDouble(body, "z"));
                return new RouteFinder(plugin.getWorldMap().grounds(requiredString(body, "world"), x, z, RouteFinder.RADIUS)).suggest(x, z);
            });
            case "route-check" -> readDraft(exchange, (user, body) -> {
                Map<String, RouteFinder.Point> route = new LinkedHashMap<>();
                for (var place : body.getAsJsonObject("route").entrySet()) {
                    JsonObject point = place.getValue().getAsJsonObject();
                    route.put(place.getKey(), new RouteFinder.Point((int) Math.floor(requiredDouble(point, "x")), (int) Math.floor(requiredDouble(point, "y")), (int) Math.floor(requiredDouble(point, "z"))));
                }
                if (!route.containsKey("center")) throw new IllegalArgumentException("Missing center");
                RouteFinder.Point center = route.get("center");
                int radius = route.values().stream().mapToInt(point -> Math.max(Math.abs(point.x() - center.x()), Math.abs(point.z() - center.z()))).max().orElse(0);
                if (radius > 160) throw new IllegalArgumentException("The parts of the road are too far apart.");
                return new RouteFinder(plugin.getWorldMap().grounds(requiredString(body, "world"), center.x(), center.z(), radius + 1)).check(route);
            });
            case "patterns" -> readDraft(exchange, (user, body) -> {
                var patterns = new PatternTools(patterns(body)).patterns();
                return Map.of("patterns", patterns.patterns(), "errors", patterns.errors());
            });
            case "pattern-expand" -> readDraft(exchange, (user, body) -> new PatternTools(patterns(body)).expand(stringValue(body, "use")));
            case "pattern-compare" -> readDraft(exchange, (user, body) -> {
                Map<String, String> uses = new LinkedHashMap<>();
                body.getAsJsonObject("uses").entrySet().forEach(entry -> uses.put(entry.getKey(), entry.getValue().getAsString()));
                Integer version = optionalInt(body, "version");
                if (version == null) throw new IllegalArgumentException("Missing version");
                return new PatternTools(patterns(body)).compare(uses, version);
            });
            case "pattern-replay" -> readDraft(exchange, (user, body) -> {
                Integer from = optionalInt(body, "from"), to = optionalInt(body, "to");
                if (from == null || to == null) throw new IllegalArgumentException("Missing version");
                return new PatternTools(patterns(body)).replay(requiredString(body, "pattern"), from, to, context(body));
            });
            case "rehearsal" -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                if (exchange.getRequestMethod().equalsIgnoreCase("DELETE")) {
                    rehearsals().stop(user);
                    sendJson(exchange, 200, Map.of("success", true));
                    return;
                }
                requireMethod(exchange, "POST", () -> {
                    JsonObject body = readJson(exchange);
                    sendJson(exchange, 200, rehearsals().start(user, new Rehearsals.Request(HermesContentType.byId(requiredString(body, "type")), requiredString(body, "path"),
                            stringValue(body, "yaml"), optionalString(body, "recipe"), players(body), level(body), optionalInt(body, "stage"), seed(body), optionalString(body, "center")), context(body)));
                });
            });
            case "bundles" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, contentService.publishedBundles().stream().map(bundle -> Map.of(
                    "id", bundle.id(), "author", bundle.author(), "at", bundle.at(), "restored", bundle.restored(),
                    "changes", bundle.changes().stream().map(change -> Map.of("type", change.type(), "path", change.path(), "kind", change.before() == null ? "new" : change.after() == null ? "removed" : "changed")).toList())).toList())));
            case "bundles/restore" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                Map<String, Object> result = contentService.restoreBundle(requiredString(readJson(exchange), "id"), name(user)).join();
                if (result.containsKey("bundle")) announce(user, List.of("bundle " + result.get("bundle")));
                sendJson(exchange, 200, result);
            }));
            case "reload" -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                if (exchange.getRequestMethod().equalsIgnoreCase("POST")) contentService.reloadNow();
                sendJson(exchange, 200, contentService.waitingReload());
            });
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private interface DraftQuestion {
        Object answer(HermesWebUser user, JsonObject body) throws IOException;
    }

    private void readDraft(HttpExchange exchange, DraftQuestion question) throws IOException {
        requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, question.answer(user, readJson(exchange)))));
    }

    private EventDraft draft(JsonObject body, int players) throws IOException {
        return EventDraft.read(HermesContentType.byId(requiredString(body, "type")), requiredString(body, "path"), stringValue(body, "yaml"), optionalString(body, "recipe"), level(body), players, context(body));
    }

    private EventDraft.Context context(JsonObject body) throws IOException {
        return EventDraft.live(patterns(body), LivePrices::enemies);
    }

    /** The patterns from the editor if they are changed there, the published ones otherwise. */
    private String patterns(JsonObject body) throws IOException {
        String draft = presentString(body, "patterns");
        return draft == null ? contentService.patterns() : draft;
    }

    private static int players(JsonObject body) {
        return Math.clamp(Objects.requireNonNullElse(optionalInt(body, "players"), 3), 1, 40);
    }

    private static int level(JsonObject body) {
        return Math.clamp(Objects.requireNonNullElse(optionalInt(body, "level"), 5), 1, 100);
    }

    private static long seed(JsonObject body) {
        String seed = optionalString(body, "seed");
        try {
            return seed.isBlank() ? 1 : Long.parseLong(seed);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("The seed must be a whole number.");
        }
    }

    private synchronized IncidentPlaces places() {
        if (incidentPlaces == null) incidentPlaces = new IncidentPlaces(plugin.getInGameLink(), plugin.getWorldMap());
        return incidentPlaces;
    }

    private synchronized Rehearsals rehearsals() {
        if (rehearsals == null) rehearsals = new Rehearsals(plugin.getInGameLink(), places());
        return rehearsals;
    }

    private void handleReviewApi(HttpExchange exchange, String relative) throws IOException {
        switch (relative) {
            case "", "/" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.AUTHOR,
                    user -> sendJson(exchange, 200, Map.of("settings", reviewService.settings(), "submissions", reviewService.list(user)))));
            case "/submit" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.AUTHOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, reviewService.submit(user, HermesContentType.byId(requiredString(body, "type")),
                        requiredString(body, "path"), stringValue(body, "yaml")));
            }));
            case "/approve" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                String id = requiredString(body, "id");
                Map<String, Object> result = reviewService.approve(user, id).join();
                announce(user, List.of(id));
                sendJson(exchange, 200, result);
            }));
            case "/reject" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, reviewService.reject(user, requiredString(body, "id"), stringValue(body, "note")));
            }));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private void handleFileApi(HttpExchange exchange, String relative) throws IOException {
        String[] parts = relative.split("/", 2);
        String type = parts[0];
        String action = parts.length > 1 ? parts[1] : "";
        if (!type.equals("daedalusModels")) {
            sendJson(exchange, 404, Map.of("error", "Not found"));
            return;
        }
        if (action.isBlank()) {
            requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> sendJson(exchange, 200, modelFileService.listModels())));
            return;
        }
        switch (action) {
            case "download" -> requireMethod(exchange, "GET", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                String itemPath = query(exchange).getOrDefault("path", "");
                byte[] bytes = modelFileService.read(itemPath);
                Headers headers = exchange.getResponseHeaders();
                headers.set("Content-Disposition", "attachment; filename=\"" + Path.of(itemPath).getFileName() + "\"");
                sendBytes(exchange, 200, "application/octet-stream", bytes);
            }));
            case "upload" -> requireMethod(exchange, "PUT", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                Map<String, String> query = query(exchange);
                String itemPath = query.getOrDefault("path", "");
                boolean overwrite = Boolean.parseBoolean(query.getOrDefault("overwrite", "false"));
                sendJson(exchange, 200, modelFileService.upload(itemPath, exchange.getRequestBody().readNBytes(modelFileService.mostBytesToRead()), overwrite).join());
            }));
            case "validate" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.VIEWER, user -> {
                Map<String, String> query = query(exchange);
                String itemPath = query.getOrDefault("path", "");
                byte[] bytes = exchange.getRequestBody().readNBytes(modelFileService.mostBytesToRead());
                if (bytes.length == 0 && !itemPath.isBlank()) {
                    bytes = modelFileService.read(itemPath);
                }
                sendJson(exchange, 200, modelFileService.validate(itemPath, bytes));
            }));
            case "move" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, modelFileService.move(requiredString(body, "path"), requiredString(body, "nextPath")).join());
            }));
            case "delete" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user -> {
                JsonObject body = readJson(exchange);
                sendJson(exchange, 200, modelFileService.delete(requiredString(body, "path")).join());
            }));
            case "reload" -> requireMethod(exchange, "POST", () -> requireUser(exchange, HermesWebRole.EDITOR, user ->
                    sendJson(exchange, 200, modelFileService.reload().join())));
            default -> sendJson(exchange, 404, Map.of("error", "Not found"));
        }
    }

    private void requireUser(HttpExchange exchange, HermesWebRole requiredRole, AuthenticatedHandler handler) throws IOException {
        Optional<UUID> playerId = accountService().authenticate(cookie(exchange, WebAccountService.SESSION_COOKIE)).join();
        if (playerId.isEmpty()) {
            playerId = authenticateProxyUser(exchange);
        }
        if (playerId.isEmpty() && debugLogin.accepts(exchange.getRemoteAddress())) {
            handler.handle(debugLogin.user());
            return;
        }
        if (playerId.isEmpty()) {
            sendJson(exchange, 401, Map.of("error", "Not authenticated"));
            return;
        }
        HermesWebUser user = effectiveUser(plugin.getRoleService().getWebUser(playerId.get()).join());
        if (!hasRole(user.role(), requiredRole)) {
            sendJson(exchange, 403, Map.of("error", user.role() == HermesWebRole.NONE
                    ? "Hermes is only for the team. An admin can give your account a role." : "Your Hermes role does not allow this."));
            return;
        }
        handler.handle(user);
    }

    private void requireViewerOrLoopback(HttpExchange exchange, ThrowingRunnable handler) throws IOException {
        if (allowLoopbackAuthoring
                && exchange.getRemoteAddress().getAddress() != null
                && exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
            handler.run();
            return;
        }
        requireUser(exchange, HermesWebRole.VIEWER, user -> handler.run());
    }

    private void requireEditorOrLoopback(HttpExchange exchange, ActorHandler handler) throws IOException {
        if (allowLoopbackAuthoring
                && exchange.getRemoteAddress().getAddress() != null
                && exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
            handler.handle("local-ai");
            return;
        }
        requireUser(exchange, HermesWebRole.EDITOR, user -> handler.handle(user.playerName()));
    }

    private WebAccountService accountService() {
        WebAccountService service = Hecate.getInstance().getWebAccountService();
        if (service == null) {
            throw new IllegalStateException("Hecate web account service is not available.");
        }
        return service;
    }

    private HermesWebUser effectiveUser(HermesWebUser stored) {
        if (stored.role().canView()) {
            return stored;
        }
        Player player = Bukkit.getPlayer(stored.playerId());
        if (player == null) {
            return stored;
        }
        if (player.hasPermission("hermes.web.admin") || player.hasPermission("qxl.web.admin") || player.hasPermission("qxl.admin")) {
            return new HermesWebUser(stored.playerId(), stored.playerName(), HermesWebRole.ADMIN);
        }
        if (player.hasPermission("hermes.web.editor") || player.hasPermission("qxl.web.editor")) {
            return new HermesWebUser(stored.playerId(), stored.playerName(), HermesWebRole.EDITOR);
        }
        if (player.hasPermission("hermes.web.author")) {
            return new HermesWebUser(stored.playerId(), stored.playerName(), HermesWebRole.AUTHOR);
        }
        if (player.hasPermission("hermes.web.viewer") || player.hasPermission("qxl.web.viewer")) {
            return new HermesWebUser(stored.playerId(), stored.playerName(), HermesWebRole.VIEWER);
        }
        return stored;
    }

    private Optional<UUID> authenticateProxyUser(HttpExchange exchange) {
        String playerId = firstHeader(exchange, "X-Hermes-Proxy-Player-Id");
        String expires = firstHeader(exchange, "X-Hermes-Proxy-Expires");
        String signature = firstHeader(exchange, "X-Hermes-Proxy-Signature");
        if (playerId == null || expires == null || signature == null) {
            return Optional.empty();
        }
        try {
            long expiresAt = Long.parseLong(expires);
            if (expiresAt < Instant.now().getEpochSecond()) {
                return Optional.empty();
            }
            String expected = signProxyPayload(playerId + ":" + expires);
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
                return Optional.empty();
            }
            return Optional.of(UUID.fromString(playerId));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private String signProxyPayload(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(hecateSessionSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private String hecateSessionSecret() {
        File webConfigFile = new File(Hecate.getInstance().getDataFolder(), "web.yml");
        // Every request that comes through the proxy asks for it, so the file is only read again after it changed.
        long modified = webConfigFile.lastModified();
        SessionSecret known = sessionSecret;
        if (known == null || known.modified() != modified) {
            known = new SessionSecret(modified, YamlConfiguration.loadConfiguration(webConfigFile).getString("sessionSecret", ""));
            sessionSecret = known;
        }
        return known.secret();
    }

    private String firstHeader(HttpExchange exchange, String name) {
        List<String> values = exchange.getRequestHeaders().get(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    private boolean hasRole(HermesWebRole actual, HermesWebRole required) {
        return switch (required) {
            case NONE -> true;
            case VIEWER -> actual.canView();
            case AUTHOR -> actual.canSubmit();
            case EDITOR -> actual.canEdit();
            case ADMIN -> actual.canAdmin();
        };
    }

    private Map<String, Object> userDto(HermesWebUser user) {
        return Map.of(
                "playerId", user.playerId().toString(),
                "playerName", user.playerName() == null ? "" : user.playerName(),
                "role", user.role().name()
        );
    }

    private void handleStatic(HttpExchange exchange, String path) throws IOException {
        String relative = path.equals("/") ? "index.html" : path.substring(1);
        Path target = staticRoot.resolve(relative).normalize();
        if (Files.isDirectory(target)) {
            target = target.resolve("index.html");
        }
        if (!target.startsWith(staticRoot.normalize()) || !Files.isRegularFile(target)) {
            Path index = staticRoot.resolve("index.html");
            if (Files.isRegularFile(index)) {
                target = index;
            } else if (sendResource(exchange, relative) || sendResource(exchange, "index.html")) {
                return;
            } else {
                sendBytes(exchange, 200, "text/html; charset=utf-8", fallbackHtml().getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
        sendBytes(exchange, 200, contentType(target), Files.readAllBytes(target));
    }

    private boolean sendResource(HttpExchange exchange, String relative) throws IOException {
        String normalized = relative == null || relative.isBlank() ? "index.html" : relative;
        if (normalized.contains("..")) {
            return false;
        }
        try (var stream = getClass().getClassLoader().getResourceAsStream("web/" + normalized)) {
            if (stream == null) {
                return false;
            }
            sendBytes(exchange, 200, contentType(Path.of(normalized)), stream.readAllBytes());
            return true;
        }
    }

    private static String fallbackHtml() {
        return """
                <!doctype html>
                <html><head><meta charset="utf-8"><link rel="icon" href="https://erethon.de/favicon.ico"><title>Erethon</title></head>
                <body style="background:#111318;color:#f4f4f5;font-family:system-ui;margin:40px">
                <h1>Erethon</h1>
                <p>Hermes API server is running. The web panel is deployed separately.</p>
                </body></html>
                """;
    }

    private static void requireMethod(HttpExchange exchange, String method, ThrowingRunnable runnable) throws IOException {
        if (!exchange.getRequestMethod().equalsIgnoreCase(method)) {
            sendJson(exchange, 405, Map.of("error", "Method not allowed"));
            return;
        }
        runnable.run();
    }

    private static JsonObject readJson(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readNBytes(MAX_JSON_BYTES + 1);
        if (body.length > MAX_JSON_BYTES) {
            throw new IllegalArgumentException("This is too much to send at once.");
        }
        return JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static String requiredString(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull() || object.get(key).getAsString().isBlank()) {
            throw new IllegalArgumentException("Missing " + key);
        }
        return object.get(key).getAsString();
    }

    private static String stringValue(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            throw new IllegalArgumentException("Missing " + key);
        }
        return object.get(key).getAsString();
    }

    private static Integer optionalInt(JsonObject body, String key) {
        if (!body.has(key) || body.get(key).isJsonNull()) return null;
        try {
            return body.get(key).getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            throw new IllegalArgumentException("'" + key + "' must be a whole number.");
        }
    }

    private static String optionalString(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }

    private static double requiredDouble(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            throw new IllegalArgumentException("Missing " + key);
        }
        double value = object.get(key).getAsDouble();
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(key + " must be finite");
        }
        return value;
    }

    private static float optionalFloat(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            return 0;
        }
        float value = object.get(key).getAsFloat();
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(key + " must be finite");
        }
        return value;
    }

    private static Map<String, String> query(HttpExchange exchange) {
        Map<String, String> result = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            result.put(key, value);
        }
        return result;
    }

    private static String clientIp(HttpExchange exchange) {
        String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return normalizeClientIp(forwarded.split(",")[0].trim());
        }
        return normalizeClientIp(exchange.getRemoteAddress().getAddress().getHostAddress());
    }

    private static String normalizeClientIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return "";
        }
        String normalized = ip.trim();
        if (normalized.equals("0:0:0:0:0:0:0:1") || normalized.equals("::1") || normalized.equals("localhost")) {
            return "127.0.0.1";
        }
        if (normalized.startsWith("::ffff:")) {
            return normalized.substring("::ffff:".length());
        }
        return normalized;
    }

    private static String cookie(HttpExchange exchange, String name) {
        List<String> cookies = exchange.getRequestHeaders().getOrDefault("Cookie", List.of());
        for (String header : cookies) {
            for (String cookie : header.split(";")) {
                String[] parts = cookie.trim().split("=", 2);
                if (parts.length == 2 && parts[0].equals(name)) {
                    return parts[1];
                }
            }
        }
        return null;
    }

    private static void setSessionCookie(HttpExchange exchange, String token) {
        exchange.getResponseHeaders().add("Set-Cookie", WebAccountService.SESSION_COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=2592000");
    }

    private static void clearSessionCookie(HttpExchange exchange) {
        exchange.getResponseHeaders().add("Set-Cookie", WebAccountService.SESSION_COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
    }

    private static void sendJson(HttpExchange exchange, int status, Object body) throws IOException {
        sendBytes(exchange, status, "application/json; charset=utf-8", GSON.toJson(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static String contentType(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }

    private interface ThrowingRunnable {
        void run() throws IOException;
    }

    private interface AuthenticatedHandler {
        void handle(HermesWebUser user) throws IOException;
    }

    private interface ActorHandler {
        void handle(String actor) throws IOException;
    }
}
