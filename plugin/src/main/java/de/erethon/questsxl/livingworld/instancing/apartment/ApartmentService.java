package de.erethon.questsxl.livingworld.instancing.apartment;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.instancing.InstanceDao;
import de.erethon.questsxl.livingworld.instancing.InstanceManager;
import de.erethon.questsxl.livingworld.instancing.InstancePersistence;
import de.erethon.questsxl.livingworld.instancing.InstanceTemplate;
import de.erethon.questsxl.livingworld.instancing.InstancedArea;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Sign;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * Service that bridges apartment rent signs to the instancing system.
 */
public class ApartmentService implements Listener {

    public static class RentalInfo {
        public final String templateId;
        public final Instant expiresAt;
        public RentalInfo(String templateId, Instant expiresAt) { this.templateId = templateId; this.expiresAt = expiresAt; }
    }

    public interface PaymentHandler {
        CompletableFuture<Boolean> hasFunds(Player player, double amount);
        CompletableFuture<Boolean> withdraw(Player player, double amount);
        default CompletableFuture<Boolean> refund(Player player, double amount) {
            return CompletableFuture.completedFuture(false);
        }
    }

    private final QuestsXL plugin;
    private final InstanceManager instanceManager;
    private final InstanceDao instanceDao;
    private final NamespacedKey templateKey;
    private final NamespacedKey priceKey;
    private final NamespacedKey durationKey;

    private BiPredicate<Player, String> rentGuard = (player, templateId) -> true;
    private PaymentHandler paymentHandler;

    private double rentCost;
    private long rentDurationMinutes;

    private final Map<UUID, Long> lastAttempt = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Set<ChunkPos>>> templateChunks = new ConcurrentHashMap<>(); // templateId -> world -> chunks
    private final Map<String, Map<ChunkPos, Set<String>>> worldChunkIndex = new ConcurrentHashMap<>(); // world -> chunk -> templateIds
    private final Map<UUID, String> currentApartment = new ConcurrentHashMap<>(); // player UUID -> current apartment template
    private final Map<UUID, String> manuallyLeftApartment = new ConcurrentHashMap<>();
    private final Set<UUID> entryInFlight = ConcurrentHashMap.newKeySet();
    private final Map<String, CompletableFuture<Boolean>> rentalOperations = new ConcurrentHashMap<>();

    public record ChunkPos(int x, int z) { }

    public ApartmentService(QuestsXL plugin, InstanceManager instanceManager) {
        this.plugin = plugin;
        this.instanceManager = instanceManager;
        this.instanceDao = instanceManager.getInstanceDao();
        this.templateKey = new NamespacedKey(plugin, "apartment_template");
        this.priceKey = new NamespacedKey(plugin, "apartment_price");
        this.durationKey = new NamespacedKey(plugin, "apartment_duration");
        loadConfig();
        refreshTemplateIndex();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void loadConfig() {
        FileConfiguration cfg = plugin.getConfig();
        cfg.addDefault("apartments.rentCost", 1);
        cfg.addDefault("apartments.rentDurationMinutes", 1440L);
        cfg.options().copyDefaults(true);
        plugin.saveConfig();

        rentCost = cfg.getDouble("apartments.rentCost", 1);
        rentDurationMinutes = cfg.getLong("apartments.rentDurationMinutes", 1440L);
    }

    public void refreshTemplateIndex() {
        templateChunks.clear();
        worldChunkIndex.clear();
        for (InstanceTemplate template : instanceManager.getTemplates()) {
            if (!template.isRentable() || template.getWorld() == null || template.getBounds() == null) {
                continue;
            }
            String worldName = template.getWorld().getName();
            for (int cx = template.getMinBlockX() >> 4; cx <= template.getMaxBlockX() >> 4; cx++) {
                for (int cz = template.getMinBlockZ() >> 4; cz <= template.getMaxBlockZ() >> 4; cz++) {
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    templateChunks.computeIfAbsent(template.getId(), key -> new ConcurrentHashMap<>())
                            .computeIfAbsent(worldName, key -> ConcurrentHashMap.newKeySet()).add(chunk);
                    worldChunkIndex.computeIfAbsent(worldName, key -> new ConcurrentHashMap<>())
                            .computeIfAbsent(chunk, key -> ConcurrentHashMap.newKeySet()).add(template.getId());
                }
            }
        }
        QuestsXL.log("[ApartmentService] Loaded " + templateChunks.size() + " templates into chunk index");
        Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.getOnlinePlayers().forEach(this::reconcilePlayer));
    }

    @EventHandler(ignoreCancelled = true)
    private void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        // Not getChunk(), it creates two objects per step and may load the chunk
        if (from.getWorld() == to.getWorld() && from.getBlockX() >> 4 == to.getBlockX() >> 4
                && from.getBlockZ() >> 4 == to.getBlockZ() >> 4) return;
        reconcilePlayer(event.getPlayer());
    }

    @EventHandler
    private void onTeleport(PlayerTeleportEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> reconcilePlayer(event.getPlayer()));
    }

    @EventHandler
    private void onWorldChanged(PlayerChangedWorldEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> reconcilePlayer(event.getPlayer()));
    }

    @EventHandler
    private void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> reconcilePlayer(event.getPlayer()), 20L);
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        currentApartment.remove(event.getPlayer().getUniqueId());
        manuallyLeftApartment.remove(event.getPlayer().getUniqueId());
        lastAttempt.remove(event.getPlayer().getUniqueId());
        entryInFlight.remove(event.getPlayer().getUniqueId());
    }

    public void reconcilePlayer(Player player) {
        if (plugin.getAnimationManager().isPlaying(player)) {
            return; // The camera moves, the return to their spot checks again
        }
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null) {
            return;
        }

        String worldName = player.getWorld().getName();
        int cx = player.getLocation().getBlockX() >> 4;
        int cz = player.getLocation().getBlockZ() >> 4;

        String manuallyLeft = manuallyLeftApartment.get(player.getUniqueId());
        if (manuallyLeft != null) {
            if (isNearApartment(manuallyLeft, worldName, cx, cz)) {
                return;
            }
            manuallyLeftApartment.remove(player.getUniqueId(), manuallyLeft);
        }

        // Check if player should leave current apartment
        String currentTemplate = currentApartment.get(player.getUniqueId());
        if (currentTemplate != null && instanceManager.isInInstance(qPlayer)) {
            boolean stillNearby = isNearApartment(currentTemplate, worldName, cx, cz);
            if (!stillNearby) {
                QuestsXL.debug(() -> "[ApartmentService] Player " + player.getName() + " moved away from apartment " + currentTemplate + ", unloading");
                instanceManager.leaveInstance(qPlayer);
                currentApartment.remove(player.getUniqueId());
                return; // Don't try to enter another apartment immediately
            }
        }

        // Don't try to enter if already in an instance
        if (instanceManager.isInInstance(qPlayer)) {
            return;
        }

        var worldIndex = worldChunkIndex.get(worldName);
        if (worldIndex == null || worldIndex.isEmpty()) {
            return;
        }

        Set<String> nearbyTemplates = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos pos = new ChunkPos(cx + dx, cz + dz);
                var templates = worldIndex.get(pos);
                if (templates != null) {
                    nearbyTemplates.addAll(templates);
                }
            }
        }

        if (nearbyTemplates.isEmpty()) {
            return;
        }

        tryEnterActiveRental(player, qPlayer, nearbyTemplates);
    }

    private void tryEnterActiveRental(Player player, QPlayer qPlayer, Set<String> nearbyTemplates) {
        UUID playerId = player.getUniqueId();
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player);
        long now = System.currentTimeMillis();
        if (instanceDao == null || characterId == null
                || now - lastAttempt.getOrDefault(playerId, 0L) < 2000L || !entryInFlight.add(playerId)) {
            return;
        }
        lastAttempt.put(playerId, now);

        InstancePersistence.fetchActiveRentals(instanceDao, characterId, Instant.now()).thenApply(rows -> rows.stream()
                .map(row -> row.templateId)
                .filter(nearbyTemplates::contains)
                .toList()).whenComplete((active, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (error != null) {
                entryInFlight.remove(playerId);
                QuestsXL.log("[ApartmentService] Failed to query active rentals: " + error.getMessage());
                return;
            }
            if (!player.isOnline() || instanceManager.isInInstance(qPlayer)
                    || !characterId.equals(plugin.getDatabaseManager().getCurrentCharacterId(player))) {
                entryInFlight.remove(playerId);
                return;
            }
            var selected = chooseNearestTemplate(player, active);
            if (selected.isEmpty()) {
                entryInFlight.remove(playerId);
                return;
            }
            String templateId = selected.get();
            instanceManager.enterInstance(qPlayer, templateId).whenComplete((instance, enterError) ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        entryInFlight.remove(playerId);
                        if (enterError != null) {
                            QuestsXL.log("[ApartmentService] Failed to enter apartment '" + templateId
                                    + "': " + enterError.getMessage());
                            return;
                        }
                        currentApartment.put(playerId, templateId);
                    }));
        }));
    }

    private java.util.Optional<String> chooseNearestTemplate(Player player, List<String> templateIds) {
        return templateIds.stream()
                .map(instanceManager::getTemplate)
                .filter(Objects::nonNull)
                .filter(InstanceTemplate::isRentable)
                .min(java.util.Comparator
                        .comparing((InstanceTemplate template) -> !template.containsPosition(new net.minecraft.core.BlockPos(
                                player.getLocation().getBlockX(), player.getLocation().getBlockY(), player.getLocation().getBlockZ())))
                        .thenComparingDouble(template -> distanceSquaredToBounds(player, template))
                        .thenComparing(InstanceTemplate::getId))
                .map(InstanceTemplate::getId);
    }

    private double distanceSquaredToBounds(Player player, InstanceTemplate template) {
        double x = Math.max(template.getMinBlockX(), Math.min(player.getX(), template.getMaxBlockX()));
        double y = Math.max(template.getMinBlockY(), Math.min(player.getY(), template.getMaxBlockY()));
        double z = Math.max(template.getMinBlockZ(), Math.min(player.getZ(), template.getMaxBlockZ()));
        return player.getLocation().distanceSquared(new org.bukkit.Location(player.getWorld(), x, y, z));
    }

    /** Whether a location is close enough to a rentable template for a tenant to keep it loaded. */
    public boolean isNearRentable(InstanceTemplate template, Location location) {
        return template.isRentable() && location.getWorld() != null
                && isNearApartment(template.getId(), location.getWorld().getName(),
                location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private boolean isNearApartment(String templateId, String worldName, int playerChunkX, int playerChunkZ) {
        var byWorld = templateChunks.get(templateId);
        if (byWorld == null) return false;
        var chunkSet = byWorld.get(worldName);
        if (chunkSet == null) return false;

        for (ChunkPos pos : chunkSet) {
            if (Math.abs(pos.x() - playerChunkX) <= 1 && Math.abs(pos.z() - playerChunkZ) <= 1) {
                return true;
            }
        }
        return false;
    }


    public NamespacedKey getTemplateKey() {
        return templateKey;
    }

    public void onInstanceLeft(Player player, String templateId) {
        currentApartment.remove(player.getUniqueId(), templateId);
    }

    /** Prevents proximity loading from undoing an explicit leave until the player walks away. */
    public void suppressProximityEntry(Player player, String templateId) {
        manuallyLeftApartment.put(player.getUniqueId(), templateId);
        currentApartment.remove(player.getUniqueId(), templateId);
    }

    public void setRentGuard(BiPredicate<Player, String> rentGuard) {
        this.rentGuard = Objects.requireNonNullElse(rentGuard, (player, templateId) -> true);
    }

    public void setPaymentHandler(PaymentHandler handler) {
        this.paymentHandler = handler;
    }

    public double getRentCost() {
        return rentCost;
    }

    public long getRentDurationMinutes() {
        return rentDurationMinutes;
    }

    public boolean isRentSign(Sign sign) {
        return getTemplateId(sign) != null;
    }

    public void tagSign(Sign sign, String templateId) {
        PersistentDataContainer container = sign.getPersistentDataContainer();
        container.set(templateKey, PersistentDataType.STRING, templateId);
        sign.update();
    }

    public void clearTag(Sign sign) {
        sign.getPersistentDataContainer().remove(templateKey);
        sign.update();
    }

    public String getTemplateId(Sign sign) {
        return sign.getPersistentDataContainer().get(templateKey, PersistentDataType.STRING);
    }

    public void setSignRentInfo(Sign sign, String templateId, double price, long durationMinutes) {
        PersistentDataContainer container = sign.getPersistentDataContainer();
        container.set(templateKey, PersistentDataType.STRING, templateId);
        container.set(priceKey, PersistentDataType.DOUBLE, price);
        container.set(durationKey, PersistentDataType.LONG, durationMinutes);
        sign.update();
    }

    public double getSignPrice(Sign sign) {
        Double price = sign.getPersistentDataContainer().get(priceKey, PersistentDataType.DOUBLE);
        return price != null ? price : rentCost;
    }

    public long getSignDuration(Sign sign) {
        Long duration = sign.getPersistentDataContainer().get(durationKey, PersistentDataType.LONG);
        return duration != null ? duration : rentDurationMinutes;
    }

    public CompletableFuture<InstancedArea> enterApartment(Player player, String templateId, Sign sign) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Player data not loaded.");
            return CompletableFuture.completedFuture(null);
        }

        InstanceTemplate template = instanceManager.getTemplate(templateId);
        if (template == null) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Template '" + templateId + "' not found");
            return CompletableFuture.completedFuture(null);
        }
        if (!template.isRentable()) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Apartment '" + templateId + "' is not currently rentable.");
            return CompletableFuture.completedFuture(null);
        }

        if (!rentGuard.test(player, templateId)) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "You cannot rent this right now.");
            return CompletableFuture.completedFuture(null);
        }

        double price = sign != null ? getSignPrice(sign) : rentCost;
        long duration = sign != null ? getSignDuration(sign) : rentDurationMinutes;

        UUID expectedCharacter = plugin.getDatabaseManager().getCurrentCharacterId(player);
        UUID playerId = player.getUniqueId();
        if (!entryInFlight.add(playerId)) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<InstancedArea> entry = ensureRental(player, qPlayer, templateId, price, duration)
                .thenCompose(allowed -> onMainThread(() -> {
            if (!allowed) {
                return CompletableFuture.<InstancedArea>completedFuture(null);
            }
            if (!player.isOnline() || expectedCharacter == null
                    || !expectedCharacter.equals(plugin.getDatabaseManager().getCurrentCharacterId(player))
                    || plugin.getDatabaseManager().getCurrentPlayer(player) != qPlayer) {
                return CompletableFuture.<InstancedArea>completedFuture(null);
            }
            return instanceManager.enterInstance(qPlayer, templateId).thenApply(instance -> {
                manuallyLeftApartment.remove(playerId, templateId);
                currentApartment.put(playerId, templateId);
                return instance;
            });
        })).thenCompose(future -> future);
        entry.whenComplete((ignored, error) -> entryInFlight.remove(playerId));
        return entry;
    }

    private <T> CompletableFuture<T> onMainThread(Supplier<T> supplier) {
        if (Bukkit.isPrimaryThread()) {
            try {
                return CompletableFuture.completedFuture(supplier.get());
            } catch (Exception e) {
                return CompletableFuture.failedFuture(e);
            }
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                future.complete(supplier.get());
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    private CompletableFuture<Boolean> ensureRental(Player player, QPlayer qPlayer, String templateId, double price, long durationMinutes) {
        if (instanceDao == null) {
            QuestsXL.log("[ApartmentService] instanceDao is null");
            return CompletableFuture.completedFuture(false);
        }

        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player);
        if (characterId == null) {
            QuestsXL.log("[ApartmentService] characterId is null for " + player.getName());
            return CompletableFuture.completedFuture(false);
        }

        String operationKey = characterId + ":" + templateId;
        return queueRentalOperation(operationKey, () ->
                InstancePersistence.fetchRentalExpiry(instanceDao, characterId, templateId).thenCompose(expiry -> {
            Instant now = Instant.now();
            if (expiry != null && expiry.isAfter(now)) {
                return CompletableFuture.completedFuture(true);
            }
            return chargeAndExtend(player, characterId, templateId, now.plus(Duration.ofMinutes(durationMinutes)), price);
        }));
    }

    private CompletableFuture<Boolean> queueRentalOperation(
            String key, Supplier<CompletableFuture<Boolean>> operation) {
        CompletableFuture<Boolean> next;
        synchronized (rentalOperations) {
            CompletableFuture<Boolean> previous = rentalOperations.getOrDefault(
                    key, CompletableFuture.completedFuture(true));
            next = previous.handle((ignored, error) -> null).thenCompose(ignored -> operation.get());
            rentalOperations.put(key, next);
        }
        CompletableFuture<Boolean> queued = next;
        next.whenComplete((ignored, error) -> rentalOperations.remove(key, queued));
        return next;
    }

    private CompletableFuture<Boolean> chargeAndExtend(Player player, UUID characterId, String templateId, Instant newExpiry, double price) {
        if (paymentHandler == null) {
            return persistRental(characterId, templateId, newExpiry);
        }

        return paymentHandler.hasFunds(player, price).thenCompose(has -> {
            if (!has) {
                MessageUtil.sendMessage(player, QuestsXL.ERROR + "You don't have enough money for this rent.");
                return CompletableFuture.completedFuture(false);
            }
            return paymentHandler.withdraw(player, price).thenCompose(success -> {
                if (!success) {
                    MessageUtil.sendMessage(player, QuestsXL.ERROR + "Payment failed.");
                    return CompletableFuture.completedFuture(false);
                }
                return persistRental(characterId, templateId, newExpiry)
                        .<CompletableFuture<Boolean>>handle((persisted, error) -> error == null
                                ? CompletableFuture.completedFuture(persisted)
                                : compensateRentalFailure(player, characterId, templateId, price, error))
                        .thenCompose(future -> future);
            });
        });
    }

    private CompletableFuture<Boolean> compensateRentalFailure(Player player, UUID characterId,
                                                                  String templateId, double price,
                                                                  Throwable persistenceError) {
        return paymentHandler.refund(player, price).handle((refunded, refundError) -> {
            if (refundError != null || !Boolean.TRUE.equals(refunded)) {
                QuestsXL.log("[ApartmentService] CRITICAL: rental persistence and payment refund failed for "
                        + characterId + "/" + templateId);
            }
            throw new CompletionException(persistenceError);
        });
    }

    private CompletableFuture<Boolean> persistRental(UUID characterId, String templateId, Instant expiry) {
        return InstancePersistence.saveRental(instanceDao, characterId, templateId, expiry);
    }
}
