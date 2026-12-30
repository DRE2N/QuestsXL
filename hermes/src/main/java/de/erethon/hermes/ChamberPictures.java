package de.erethon.hermes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.erethon.ariadne.Ariadne;
import de.erethon.ariadne.dungeon.Difficulty;
import de.erethon.ariadne.dungeon.Dungeon;
import de.erethon.ariadne.dungeon.Oath;
import de.erethon.ariadne.generate.BuiltChamber;
import de.erethon.ariadne.generate.ChamberGenerator;
import de.erethon.ariadne.generate.ChamberKind;
import de.erethon.ariadne.generate.ChamberPlan;
import de.erethon.ariadne.generate.Reward;
import de.erethon.ariadne.generate.Route;
import de.erethon.ariadne.generate.Tile;
import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;

/** Draws the chambers of a recorded run from above. They are planned again from the seed of the run, because nothing is left of them in the world. */
final class ChamberPictures {

    /** How high above the feet the chamber is cut open. */
    private static final int CUT = 3;
    private static final int MOST_DOORS = 3;
    /** Chambers can have changed since the run. Then the players would have walked through walls. */
    private static final double LEAST_FITTING = .8;

    private record Layout(ChamberPlan plan, int[] ground, double fitting) {}

    private ChamberPictures() {}

    /**
     * @param recording as {@link DungeonRuns} gives it
     * @param number    the place of the chamber among all that the group entered, from 0
     * @return one pixel for each block, or null if the chamber cannot be planned like it was
     */
    static byte[] draw(Ariadne ariadne, JsonObject recording, int number, WorldMap colors) {
        JsonObject about = recording.getAsJsonObject("run");
        JsonArray names = recording.getAsJsonArray("names");
        List<JsonObject> chambers = rows(recording, "moments").stream().filter(moment -> names.get(moment.get("kind").getAsInt()).getAsString().equals("chamber")).toList();
        Dungeon dungeon = ariadne.dungeons().get(about.get("dungeon").getAsString());
        if (dungeon == null || number < 0 || number >= chambers.size() || about.get("seed").isJsonNull()) return null;
        JsonObject moment = chambers.get(number), details = moment.getAsJsonObject("details");
        if (!details.has("x") || !details.has("width")) return null;
        int from = moment.get("at").getAsInt(), until = number + 1 < chambers.size() ? chambers.get(number + 1).get("at").getAsInt() : Integer.MAX_VALUE;
        List<int[]> steps = rows(recording, "stays").stream().filter(stay -> stay.get("at").getAsInt() >= from && stay.get("at").getAsInt() < until)
                .map(stay -> new int[]{(int) Math.floor(stay.get("x").getAsDouble()) - details.get("x").getAsInt(), (int) Math.floor(stay.get("z").getAsDouble()) - details.get("z").getAsInt()}).toList();

        long seed = Long.parseLong(about.get("seed").getAsString());
        int chamber = moment.get("chamber").getAsInt();
        Layout best = null;
        for (ChamberPlan plan : plans(ariadne, dungeon, about, details, seed, chamber)) {
            if (plan.width != details.get("width").getAsInt() || plan.depth != details.get("depth").getAsInt()) continue;
            int[] ground = ground(plan);
            double fitting = steps.isEmpty() ? 1 : steps.stream().filter(step -> isInside(plan, step) && ground[step[1] * plan.width + step[0]] >= 0).count() / (double) steps.size();
            if (best == null || fitting > best.fitting) best = new Layout(plan, ground, fitting);
        }
        if (best == null || best.fitting < LEAST_FITTING) return null;
        return paint(best, dungeon.onFloor(chamber / dungeon.chambersPerFloor()), seed + chamber, colors);
    }

    /** The recording does not say how many doors a group could choose from, which changes what is built. */
    private static List<ChamberPlan> plans(Ariadne ariadne, Dungeon dungeon, JsonObject about, JsonObject details, long seed, int chamber) {
        Map<String, BuiltChamber> chambers = ariadne.chambers().all();
        String name = text(details, "built");
        BuiltChamber built = name == null ? null : chambers.get(name);
        if (name != null && built == null) return List.of();
        ChamberKind kind = ChamberKind.valueOf(details.get("kind").getAsString().toUpperCase(Locale.ROOT));
        String oaths = text(about, "oaths");
        List<Oath> taken = oaths == null ? List.of() : Arrays.stream(Oath.values()).filter(oath -> List.of(oaths.toUpperCase(Locale.ROOT).split("[^A-Z_]+")).contains(oath.name())).toList();
        Difficulty difficulty = Difficulty.of(dungeon, about.get("level").getAsInt(), taken, about.get("size").getAsInt());
        List<Route.Layout> layouts = new ArrayList<>();
        for (boolean extraDoor : new boolean[]{false, true}) {
            Route route = new Route(dungeon, Reward.of(ariadne.powers().all()), chambers, seed, difficulty, extraDoor);
            if (kind == ChamberKind.SECRET) {
                for (int doors = 1; doors <= MOST_DOORS; doors++) layouts.add(route.secret(chamber, doors));
            } else if (!dungeon.isRaid()) {
                layouts.add(route.layout(chamber, kind, built));
            }
        }
        // Raids and solo trials never mirror a chamber. Only the place of its rubble can differ.
        if (built != null) layouts.add(new Route(dungeon, List.of(), chambers, seed, difficulty, false).only(built));
        return layouts.stream().filter(layout -> Objects.equals(layout.name(), name)).map(Route.Layout::plan).toList();
    }

    /** The highest place to stand on in every column that players can reach, otherwise -1. */
    private static int[] ground(ChamberPlan plan) {
        int[] ground = new int[plan.width * plan.depth];
        Arrays.fill(ground, -1);
        for (ChamberPlan.Point point : ChamberGenerator.reachable(plan)) {
            int column = point.z() * plan.width + point.x();
            ground[column] = Math.max(ground[column], point.y());
        }
        return ground;
    }

    private static byte[] paint(Layout layout, Dungeon style, long seed, WorldMap colors) {
        ChamberPlan plan = layout.plan;
        Material[] blocks = blocks(plan, style, seed);
        BufferedImage image = new BufferedImage(plan.width, plan.depth, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < plan.width; x++) {
            int north = Integer.MIN_VALUE;
            for (int z = 0; z < plan.depth; z++) {
                int ground = layout.ground[z * plan.width + x], top = Math.min(plan.height - 1, ground >= 0 ? ground : plan.entry().y() + CUT);
                if (ground < 0 && isDrawn(blocks[plan.index(x, top, z)])) {
                    image.setRGB(x, z, 0xFF000000 | WorldMap.WALL);
                    north = Integer.MIN_VALUE;
                    continue;
                }
                int y = top;
                while (y >= 0 && !isDrawn(blocks[plan.index(x, y, z)])) y--;
                if (y >= 0) image.setRGB(x, z, 0xFF000000 | colors.shaded(blocks[plan.index(x, y, z)], y, north));
                north = y < 0 ? Integer.MIN_VALUE : y;
            }
        }
        return WorldMap.png(image);
    }

    /** Picks the same blocks as the plots of Ariadne, null for air. */
    private static Material[] blocks(ChamberPlan plan, Dungeon style, long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        List<Material> palette = plan.palette().stream().map(look -> Bukkit.createBlockData(look.block()).getMaterial()).toList();
        Map<Tile, List<Material>> themed = new EnumMap<>(style.blocks());
        Material[] blocks = new Material[plan.volume()];
        for (int index = 0; index < blocks.length; index++) {
            Tile tile = plan.tile(index);
            if (tile == Tile.AIR) continue;
            if (tile.isThemed()) {
                List<Material> options = themed.get(tile);
                blocks[index] = options.get(random.nextInt(options.size()));
            } else {
                blocks[index] = palette.get(plan.builtBlock(index));
            }
        }
        return blocks;
    }

    private static boolean isDrawn(Material block) {
        return block != null && !WorldMap.isSeenThrough(block);
    }

    private static boolean isInside(ChamberPlan plan, int[] step) {
        return step[0] >= 0 && step[1] >= 0 && step[0] < plan.width && step[1] < plan.depth;
    }

    private static String text(JsonObject from, String key) {
        JsonElement value = from.get(key);
        return value == null || value.isJsonNull() || value.getAsString().isEmpty() ? null : value.getAsString();
    }

    private static List<JsonObject> rows(JsonObject recording, String section) {
        JsonObject content = recording.getAsJsonObject(section);
        JsonArray columns = content.getAsJsonArray("columns");
        List<JsonObject> rows = new ArrayList<>();
        for (JsonElement values : content.getAsJsonArray("rows")) {
            JsonObject row = new JsonObject();
            for (int i = 0; i < columns.size(); i++) row.add(columns.get(i).getAsString(), values.getAsJsonArray().get(i));
            rows.add(row);
        }
        return rows;
    }
}
