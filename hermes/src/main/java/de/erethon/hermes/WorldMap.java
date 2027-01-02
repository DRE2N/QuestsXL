package de.erethon.hermes;

import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Draws the loaded or saved chunks from above, one pixel for each block. It never generates terrain. */
final class WorldMap {
    /** Blocks along each side of a tile. */
    static final int TILE = 64;
    private static final int CHUNKS = TILE / 16;
    private static final int MOST_TILES = 800;
    private static final long KEPT_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final int WATER = 0x264A78;
    static final int WALL = 0x23211F;

    private record Key(String world, int x, int z, int top) {}
    private record Tile(CompletableFuture<byte[]> image, long drawnAt) {}

    private final Plugin plugin;
    private final Map<Material, Integer> colors = new EnumMap<>(Material.class);
    /** One at a time, because every tile loads chunks. */
    private final ExecutorService painter = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Hermes map");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final Map<Key, Tile> tiles = new LinkedHashMap<>(64, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Tile> eldest) {
            return size() > MOST_TILES;
        }
    };

    WorldMap(Plugin plugin) {
        this.plugin = plugin;
        readColors(new File(plugin.getDataFolder().getParentFile(), "Atlas/colors.yml"));
    }

    /** @return the terrain that Atlas has scanned most recently, null if there is none */
    Path terrain() throws IOException {
        Path folder = plugin.getDataFolder().toPath().resolveSibling("Atlas/minimap");
        if (!Files.isDirectory(folder)) return null;
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().matches("world_.*_biomes_terrain_\\d+\\.bin\\.gz"))
                    .max(Comparator.comparingLong(file -> file.toFile().lastModified())).orElse(null);
        }
    }

    void close() {
        painter.shutdownNow();
    }

    /**
     * @param top the highest block that is drawn, so that the map can show what is below a roof
     * @return a PNG that is transparent where the world has no chunks
     */
    CompletableFuture<byte[]> tile(String worldName, int x, int z, Integer top, boolean fresh) {
        World world = world(worldName);
        int highest = world.getMaxHeight() - 1;
        Key key = new Key(world.getName(), x, z, top == null ? highest : Math.clamp(top, world.getMinHeight(), highest));
        synchronized (tiles) {
            Tile known = tiles.get(key);
            if (known != null && !known.image.isCompletedExceptionally() && !(fresh && known.image.isDone())
                    && System.currentTimeMillis() - known.drawnAt < KEPT_MILLIS) return known.image;
            CompletableFuture<byte[]> image = CompletableFuture.supplyAsync(() -> draw(world, key), painter);
            tiles.put(key, new Tile(image, System.currentTimeMillis()));
            return image;
        }
    }

    /** @return the height to stand on, null if there is nothing below the given height */
    CompletableFuture<Integer> ground(String worldName, int x, int z, Integer top) {
        World world = world(worldName);
        int highest = top == null ? world.getMaxHeight() - 1 : Math.clamp(top, world.getMinHeight(), world.getMaxHeight() - 1);
        return snapshot(world, x >> 4, z >> 4).thenApply(chunk -> {
            if (chunk == null) return null;
            int y = surface(chunk, x & 15, z & 15, highest, world.getMinHeight());
            return y < world.getMinHeight() ? null : y + 1;
        });
    }

    /** @param beside the block that was probably meant if there is none here, as a position like -490.6 is block -491 */
    record BlockAt(String block, Beside beside) {}
    record Beside(String block, int x, int z) {}

    /** @return null if the world has no chunk there */
    CompletableFuture<BlockAt> block(String worldName, int x, int y, int z) {
        World world = world(worldName);
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return CompletableFuture.completedFuture(new BlockAt("air", null));
        return material(world, x, y, z).thenCompose(here -> {
            if (here == null) return CompletableFuture.completedFuture(null);
            if (!here.isAir()) return CompletableFuture.completedFuture(new BlockAt(here.getKey().getKey(), null));
            List<int[]> candidates = new ArrayList<>();
            if (z < 0) candidates.add(new int[]{x, z - 1});
            if (x < 0) candidates.add(new int[]{x - 1, z});
            if (x < 0 && z < 0) candidates.add(new int[]{x - 1, z - 1});
            CompletableFuture<Beside> beside = CompletableFuture.completedFuture(null);
            for (int[] at : candidates) {
                beside = beside.thenCompose(found -> found != null ? CompletableFuture.completedFuture(found) : material(world, at[0], y, at[1])
                        .thenApply(block -> block == null || block.isAir() ? null : new Beside(block.getKey().getKey(), at[0], at[1])));
            }
            return beside.thenApply(found -> new BlockAt("air", found));
        });
    }

    private CompletableFuture<Material> material(World world, int x, int y, int z) {
        return snapshot(world, x >> 4, z >> 4).thenApply(chunk -> chunk == null ? null : chunk.getBlockType(x & 15, y, z & 15));
    }

    /** Heights of a square, so that every chunk is only read once. Water has none. */
    java.util.function.BiFunction<Integer, Integer, Integer> grounds(String worldName, int x, int z, int radius) {
        World world = world(worldName);
        java.util.Map<Long, CompletableFuture<ChunkSnapshot>> chunks = new java.util.HashMap<>();
        for (int cx = x - radius >> 4; cx <= x + radius >> 4; cx++) {
            for (int cz = z - radius >> 4; cz <= z + radius >> 4; cz++) chunks.put(org.bukkit.Chunk.getChunkKey(cx, cz), snapshot(world, cx, cz));
        }
        CompletableFuture.allOf(chunks.values().toArray(CompletableFuture[]::new)).join();
        return (px, pz) -> {
            CompletableFuture<ChunkSnapshot> found = chunks.get(org.bukkit.Chunk.getChunkKey(px >> 4, pz >> 4));
            ChunkSnapshot chunk = found == null ? null : found.join();
            if (chunk == null) return null;
            int y = surface(chunk, px & 15, pz & 15, world.getMaxHeight() - 1, world.getMinHeight());
            // A road goes below the trees.
            while (y >= world.getMinHeight() && isTree(chunk.getBlockType(px & 15, y, pz & 15))) y = surface(chunk, px & 15, pz & 15, y - 1, world.getMinHeight());
            return y < world.getMinHeight() || chunk.getBlockType(px & 15, y, pz & 15) == Material.WATER ? null : y + 1;
        };
    }

    static World world(String name) {
        World world = Bukkit.getWorld(name);
        if (world == null) throw new IllegalArgumentException("The world " + name + " is not loaded.");
        return world;
    }

    private CompletableFuture<ChunkSnapshot> snapshot(World world, int x, int z) {
        CompletableFuture<ChunkSnapshot> result = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> world.getChunkAtAsync(x, z, false).whenComplete((chunk, exception) -> {
            try {
                if (exception != null) result.completeExceptionally(exception);
                else result.complete(chunk == null ? null : chunk.getChunkSnapshot(true, false, false));
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            }
        }));
        return result.orTimeout(30, TimeUnit.SECONDS);
    }

    private byte[] draw(World world, Key key) {
        // The shading compares with the block to the north, which can be in the row of chunks above.
        List<CompletableFuture<ChunkSnapshot>> chunks = new ArrayList<>();
        for (int z = -1; z < CHUNKS; z++) {
            for (int x = 0; x < CHUNKS; x++) chunks.add(snapshot(world, key.x * CHUNKS + x, key.z * CHUNKS + z));
        }
        int bottom = world.getMinHeight();
        BufferedImage image = new BufferedImage(TILE, TILE, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < TILE; x++) {
            ChunkSnapshot north = chunks.get(x >> 4).join();
            int previous = north == null ? Integer.MIN_VALUE : surface(north, x & 15, 15, key.top, bottom);
            for (int z = 0; z < TILE; z++) {
                ChunkSnapshot chunk = chunks.get(((z >> 4) + 1) * CHUNKS + (x >> 4)).join();
                if (chunk == null) {
                    previous = Integer.MIN_VALUE;
                    continue;
                }
                int y = surface(chunk, x & 15, z & 15, key.top, bottom);
                if (y >= bottom) image.setRGB(x, z, 0xFF000000 | color(chunk, x & 15, y, z & 15, previous, key.top, bottom));
                previous = y;
            }
        }
        return png(image);
    }

    static byte[] png(BufferedImage image) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", output);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return output.toByteArray();
    }

    /** @return the height of the highest block worth drawing, below the bottom if there is none */
    private static int surface(ChunkSnapshot chunk, int x, int z, int top, int bottom) {
        int y = Math.min(top, chunk.getHighestBlockYAt(x, z) + 1);
        while (y >= bottom && isSeenThrough(chunk.getBlockType(x, y, z))) y--;
        return y;
    }

    private int color(ChunkSnapshot chunk, int x, int y, int z, int north, int top, int bottom) {
        // Solid ground that goes on above the cut is the wall of a cave or a building.
        if (y == top && top < chunk.getHighestBlockYAt(x, z)) return WALL;
        Material type = chunk.getBlockType(x, y, z);
        int depth = 0;
        while (y - depth > bottom && chunk.getBlockType(x, y - depth, z) == Material.WATER) depth++;
        if (depth > 0) type = chunk.getBlockType(x, y - depth, z);
        int color = muted(color(type));
        if (depth > 0) color = mix(color, WATER, Math.min(.85, .45 + depth * .06));
        return shade(color, y, north);
    }

    /** @param north the height of the block to the north, or the lowest number if there is none */
    int shaded(Material type, int y, int north) {
        return shade(muted(color(type)), y, north);
    }

    private static int shade(int color, int y, int north) {
        return north == Integer.MIN_VALUE ? color : shade(color, Math.clamp(1 + (y - north) * .09, .72, 1.22));
    }

    private static boolean isTree(Material type) {
        return type.name().endsWith("_LEAVES") || type.name().endsWith("_LOG") || type.name().endsWith("_WOOD");
    }

    static boolean isSeenThrough(Material type) {
        if (type.isAir()) return true;
        if (type == Material.WATER || type == Material.LAVA) return false;
        if (type == Material.BARRIER || type == Material.LIGHT || type == Material.STRUCTURE_VOID) return true;
        // Plants, torches, buttons and the like. Snow and paths tell more about a place than what is below.
        return !type.isSolid() && !type.isOccluding() && type != Material.SNOW && !type.name().endsWith("_RAIL") && type != Material.RAIL;
    }

    private int color(Material type) {
        Integer known = colors.get(type);
        if (known != null) return known;
        return type.isBlock() ? type.createBlockData().getMapColor().asRGB() : 0x7F7F7F;
    }

    /** The average colors of the textures, if the map plugin has them. */
    private void readColors(File file) {
        if (!file.isFile()) return;
        var section = YamlConfiguration.loadConfiguration(file).getConfigurationSection("colors");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            Material type = Material.matchMaterial(section.getString(key + ".name", ""));
            String rgb = section.getString(key + ".rgb", "");
            if (type != null && rgb.toLowerCase(Locale.ROOT).matches("[0-9a-f]{6}")) colors.put(type, Integer.parseInt(rgb, 16));
        }
    }

    private static int muted(int color) {
        double red = color >> 16 & 255, green = color >> 8 & 255, blue = color & 255;
        double gray = red * .3 + green * .59 + blue * .11;
        return rgb((red * .62 + gray * .38) * 1.12 + 8, (green * .62 + gray * .38) * 1.12 + 8, (blue * .62 + gray * .38) * 1.12 + 8);
    }

    private static int shade(int color, double factor) {
        return rgb((color >> 16 & 255) * factor, (color >> 8 & 255) * factor, (color & 255) * factor);
    }

    private static int mix(int color, int other, double share) {
        return rgb((color >> 16 & 255) * (1 - share) + (other >> 16 & 255) * share, (color >> 8 & 255) * (1 - share) + (other >> 8 & 255) * share,
                (color & 255) * (1 - share) + (other & 255) * share);
    }

    private static int rgb(double red, double green, double blue) {
        return (int) Math.clamp(red, 0, 255) << 16 | (int) Math.clamp(green, 0, 255) << 8 | (int) Math.clamp(blue, 0, 255);
    }
}
