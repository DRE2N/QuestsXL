package de.erethon.questsxl.scenery;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.BlockVector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;

/** All scenery by name. What the team has built is in a folder, one file each, and goes before what comes with the plugin. */
public final class SceneryLibrary {

    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,47}";
    public static final int MAXIMUM_SIZE = 16;
    public static final int MAXIMUM_BLOCKS = 250;

    /** Nothing of these can be seen on a display. */
    private static final Set<Material> INVISIBLE = Set.of(Material.WATER, Material.LAVA, Material.BUBBLE_COLUMN, Material.BARRIER, Material.LIGHT, Material.STRUCTURE_VOID);
    private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final File folder;
    private final Map<String, Scenery> all = new TreeMap<>();
    /** Models of Daedalus that content has asked for, see {@link #get}. */
    private final Map<String, Scenery> models = new TreeMap<>();
    private final Map<String, Location> built = new TreeMap<>();

    public SceneryLibrary(@NotNull File folder) {
        this.folder = folder;
        reload();
    }

    public synchronized void reload() {
        built.clear();
        Set<String> there = new HashSet<>();
        for (BuiltInScenery scenery : BuiltInScenery.values()) {
            put(scenery.id(), scenery.shape());
            there.add(scenery.id());
        }
        readFolder(there);
        all.keySet().retainAll(there);
        share();
    }

    private void readFolder(Set<String> there) {
        File[] files = folder.listFiles((directory, name) -> name.endsWith(".yml"));
        if (files == null) return;
        for (File file : files) {
            String id = file.getName().substring(0, file.getName().length() - 4);
            try {
                YamlConfiguration saved = new YamlConfiguration();
                saved.load(file);
                put(id, new Scenery.Shape(saved.getDouble("width", 1), saved.getDouble("height", 1), saved.getStringList("blocks").stream().map(Scenery.Part::read).toList()));
                there.add(id);
                built.put(id, saved.getLocation("built"));
            } catch (IOException | InvalidConfigurationException | IllegalArgumentException exception) {
                QuestsXL.get().getLogger().log(Level.WARNING, "The scenery " + file.getName() + " cannot be read.", exception);
            }
        }
    }

    private void put(String id, Scenery.Shape shape) {
        Scenery known = all.get(id);
        if (known == null) all.put(id, new Scenery(id, shape, false));
        else known.change(shape);
    }

    public synchronized @NotNull Scenery get(@NotNull String name) {
        String id = name.trim().toLowerCase(Locale.ROOT);
        Scenery scenery = all.containsKey(id) ? all.get(id) : model(id);
        if (scenery == null) throw new IllegalArgumentException("There is no scenery called '" + name + "'.");
        return scenery;
    }

    private @Nullable Scenery model(String id) {
        Scenery.Shape shape = DaedalusLink.isThere() ? DaedalusLink.shape(id) : null;
        if (shape == null) return null;
        Scenery scenery = models.computeIfAbsent(id, ignored -> new Scenery(id, shape, true));
        // The model may have been uploaded again.
        scenery.change(shape);
        return scenery;
    }

    /** What is built of blocks, and then the models. */
    public synchronized @NotNull Collection<Scenery> all() {
        List<Scenery> result = new ArrayList<>(all.values());
        if (DaedalusLink.isThere()) for (String id : DaedalusLink.models()) if (!all.containsKey(id)) result.add(get(id));
        return result;
    }

    /** Whether something built of blocks has this name. */
    public synchronized boolean isTaken(@NotNull String id) {
        return all.containsKey(id);
    }

    /** Lets the team place it as props. */
    private void share() {
        if (!DaedalusLink.isThere()) return;
        Map<String, Scenery.Shape> shapes = new TreeMap<>();
        all.forEach((id, scenery) -> shapes.put(id, scenery.shape()));
        DaedalusLink.share(shapes);
    }

    /** Whether the team has built it. */
    public synchronized boolean isBuilt(@NotNull String id) {
        return built.containsKey(id);
    }

    /** Where the team has built it, or null if its world is not there. */
    public synchronized @Nullable Location builtAt(@NotNull String id) {
        return built.get(id);
    }

    /**
     * Saves the blocks between two corners.
     *
     * @throws IllegalArgumentException if it is empty or too large, with a text for the builder
     */
    public synchronized @NotNull Scenery save(@NotNull String id, @NotNull World world, @NotNull BlockVector from, @NotNull BlockVector to) throws IOException {
        if (!all.containsKey(id) && model(id) != null) throw new IllegalArgumentException("There is already a model called '" + id + "'. Choose another name.");
        int width = to.getBlockX() - from.getBlockX() + 1, height = to.getBlockY() - from.getBlockY() + 1, depth = to.getBlockZ() - from.getBlockZ() + 1;
        if (Math.max(width, Math.max(height, depth)) > MAXIMUM_SIZE) {
            throw new IllegalArgumentException("The selection is " + width + "×" + height + "×" + depth + " blocks. At most " + MAXIMUM_SIZE + " in every direction are possible.");
        }
        List<String> blocks = new ArrayList<>();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
            Block block = world.getBlockAt(from.getBlockX() + x, from.getBlockY() + y, from.getBlockZ() + z);
            if (block.isEmpty() || INVISIBLE.contains(block.getType()) || isCovered(block, from, to)) continue;
            blocks.add(block.getBlockData().getAsString(true) + " " + (x + 0.5 - width / 2.0) + " " + y + " " + (z + 0.5 - depth / 2.0));
        }
        if (blocks.isEmpty()) throw new IllegalArgumentException("There are no blocks in the selection.");
        if (blocks.size() > MAXIMUM_BLOCKS) throw new IllegalArgumentException("The selection has " + blocks.size() + " visible blocks. At most " + MAXIMUM_BLOCKS + " are possible.");
        Location place = new Location(world, from.getBlockX() + width / 2.0, to.getBlockY() + 1, from.getBlockZ() + depth / 2.0);
        YamlConfiguration saved = new YamlConfiguration();
        saved.set("width", Math.max(width, depth));
        saved.set("height", height);
        saved.set("built", place);
        saved.set("blocks", blocks);
        saved.save(file(id));
        put(id, new Scenery.Shape(Math.max(width, depth), height, blocks.stream().map(Scenery.Part::read).toList()));
        built.put(id, place);
        share();
        new SceneryChangedEvent(id, file(id).toPath(), false).callEvent();
        return get(id);
    }

    private static boolean isCovered(Block block, BlockVector from, BlockVector to) {
        for (BlockFace side : SIDES) {
            Block other = block.getRelative(side);
            // What lies outside is not saved, so it does not cover anything.
            if (!other.getLocation().toVector().isInAABB(from, to) || !other.getType().isOccluding()) return false;
        }
        return true;
    }

    /** Deletes what the team has built. If the plugin has something of that name, that is back. */
    public synchronized void delete(@NotNull String id) throws IOException {
        java.nio.file.Files.deleteIfExists(file(id).toPath());
        built.remove(id);
        BuiltInScenery original = java.util.Arrays.stream(BuiltInScenery.values()).filter(scenery -> scenery.id().equals(id)).findFirst().orElse(null);
        if (original == null) all.remove(id);
        else put(id, original.shape());
        share();
        new SceneryChangedEvent(id, file(id).toPath(), true).callEvent();
    }

    private File file(String id) {
        return new File(folder, id + ".yml");
    }
}
