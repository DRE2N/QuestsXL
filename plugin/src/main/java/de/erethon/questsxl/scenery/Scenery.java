package de.erethon.questsxl.scenery;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Things that content can put into the world without changing it, built out of displayed blocks.
 * Each line is a block, the middle of its bottom (x y z), its size (x y z), and optionally how far it is turned and tilted.
 */
public enum Scenery {

    FIREPLACE(2.6, 1.6, """
            campfire[lit=false] 0 0 0 1.5 1.5 1.5 20
            cobblestone 1 0 0.2 0.5 0.35 0.45 15
            mossy_cobblestone 0.55 0 0.9 0.45 0.4 0.5 50
            cobblestone -0.35 0 0.95 0.5 0.3 0.45 80
            andesite -0.95 0 0.3 0.45 0.4 0.45 10
            cobblestone -0.8 0 -0.6 0.5 0.35 0.4 40
            mossy_cobblestone 0 0 -1 0.45 0.35 0.5 0
            cobblestone 0.8 0 -0.65 0.45 0.4 0.45 60
            spruce_fence -0.95 0 0 0.9 2 0.9
            spruce_fence 0.95 0 0 0.9 2 0.9
            stripped_spruce_log[axis=x] 0 1.8 0 2.4 0.14 0.14
            cauldron 0 0.85 0 0.65 0.65 0.65 10
            spruce_log[axis=x] 0.2 0 1.8 1.9 0.5 0.5 8
            spruce_log[axis=x] -0.3 0 -1.8 1.6 0.5 0.5 -12
            """),
    FIREPLACE_LIT(2.6, 1.6, """
            campfire[lit=true] 0 0 0 1.5 1.5 1.5 20
            cobblestone 1 0 0.2 0.5 0.35 0.45 15
            mossy_cobblestone 0.55 0 0.9 0.45 0.4 0.5 50
            cobblestone -0.35 0 0.95 0.5 0.3 0.45 80
            andesite -0.95 0 0.3 0.45 0.4 0.45 10
            cobblestone -0.8 0 -0.6 0.5 0.35 0.4 40
            mossy_cobblestone 0 0 -1 0.45 0.35 0.5 0
            cobblestone 0.8 0 -0.65 0.45 0.4 0.45 60
            spruce_log[axis=x] 0.2 0 1.8 1.9 0.5 0.5 8
            spruce_log[axis=x] -0.3 0 -1.8 1.6 0.5 0.5 -12
            """),
    FIREPLACE_RUINED(2.4, 1.2, """
            coarse_dirt 0 0 0 1.7 0.12 1.7 20
            gray_concrete_powder 0 0.1 0 1 0.08 1 50
            cobblestone 1 0 0.2 0.5 0.35 0.45 15
            mossy_cobblestone 0.7 0 1.2 0.45 0.4 0.5 50
            cobblestone -1.3 0 0.95 0.5 0.3 0.45 80
            andesite -0.9 0 -0.2 0.45 0.4 0.45 10
            cobblestone 0.3 0 -1.1 0.5 0.35 0.4 40
            spruce_log[axis=x] 0.1 0.15 0.1 1.5 0.35 0.35 35 12
            spruce_log[axis=x] -0.2 0.2 -0.2 1.4 0.3 0.3 110 -10
            spruce_fence -0.95 0 0 0.9 1.5 0.9 0 14
            """),
    WASTE(2.4, 1.8, """
            coarse_dirt 0 0 0 2.4 0.3 2.2 15
            podzol 0.15 0.25 -0.1 1.6 0.35 1.5 40
            composter[level=7] -0.55 0.2 -0.35 1.1 1.1 1.1 12
            barrel[facing=up] 0.75 0.35 -0.45 0.75 1 0.75 25 14
            barrel[facing=east] 0.35 0.3 0.75 1 0.7 0.7 -30
            bone_block[axis=x] -0.7 0.3 0.75 0.75 0.2 0.2 35
            bone_block[axis=x] -0.55 0.3 0.95 0.6 0.16 0.16 -40
            brown_wool 0.05 0.6 0.15 0.6 0.25 0.5 60
            melon -1.05 0 0.35 0.4 0.4 0.4 20
            brown_mushroom 0.95 0.3 0.45 0.7 0.7 0.7
            red_mushroom -0.1 0.6 -0.95 0.6 0.6 0.6
            """),
    SUPPLIES(2.6, 1.9, """
            barrel[facing=up] -0.7 0 -0.4 0.95 1.05 0.95 10
            barrel[facing=up] 0.35 0 -0.7 0.95 1.05 0.95 40
            barrel[facing=up] -0.2 1.05 -0.55 0.9 1 0.9 25
            spruce_planks 0.75 0 0.4 1 0.9 1 -12
            stripped_spruce_wood 0.75 0.9 0.4 1.06 0.08 1.06 -12
            hay_block -0.45 0 0.75 0.95 0.7 0.95 20
            white_wool 0.7 0.95 0.4 0.55 0.45 0.45 30
            brown_wool 1.45 0 -0.35 0.55 0.5 0.45 -25
            lantern -0.45 0.7 0.75 0.7 0.7 0.7
            """),
    SUPPLY_POST(3.4, 3, """
            spruce_fence -1.6 0 -1.4 1 2.7 1
            spruce_fence 1.6 0 -1.4 1 2.7 1
            spruce_fence -1.6 0 1.4 1 2.3 1
            spruce_fence 1.6 0 1.4 1 2.3 1
            white_wool 0 2.45 0 3.7 0.1 3.3 0 -7
            red_wool -1.2 2.47 0 0.6 0.1 3.34 0 -7
            red_wool 1.2 2.47 0 0.6 0.1 3.34 0 -7
            barrel[facing=up] -1.1 0 -0.8 0.95 1.05 0.95 10
            barrel[facing=up] -0.1 0 -0.95 0.95 1.05 0.95 40
            barrel[facing=up] -0.6 1.05 -0.85 0.9 1 0.9 25
            spruce_planks 1 0 -0.7 1.05 0.95 1.05 8
            hay_block 1 0.95 -0.7 0.8 0.6 0.8 25
            hay_block -1.1 0 0.5 0.95 0.75 0.95 -10
            white_wool 1.05 0 0.6 0.65 0.5 0.55 30
            brown_wool 0.55 0 0.95 0.55 0.45 0.5 -25
            lantern[hanging=true] 0 1.7 0.9 0.8 0.8 0.8
            """),
    CAMP(5, 2.4, """
            campfire[lit=true] 0 0 0 1.3 1.3 1.3 20
            brown_wool -2.4 0.8 -1.55 2.6 0.12 2.2 0 50
            brown_wool -2.4 0.8 -3.05 2.6 0.12 2.2 0 -50
            spruce_log[axis=x] -2.4 1.55 -2.3 2.9 0.16 0.16
            gray_wool 2.5 0.76 -1.35 2.4 0.12 2.1 0 50
            gray_wool 2.5 0.76 -2.75 2.4 0.12 2.1 0 -50
            spruce_log[axis=x] 2.5 1.5 -2.05 2.7 0.16 0.16
            spruce_log[axis=x] 0.1 0 1.8 2 0.5 0.5 8
            spruce_log[axis=x] -1.9 0 0.7 1.6 0.5 0.5 75
            barrel[facing=up] 2.1 0 0.7 0.9 1 0.9 10
            barrel[facing=up] 2.8 0 0.1 0.9 1 0.9 40
            red_banner[rotation=0] 0 0 -2.4 1.4 1.5 1.4
            """),
    WAR_CAMP(6, 4, """
            campfire[lit=true] 0 0 0 1.8 1.8 1.8 20
            red_wool -3 1.12 -2 3.4 0.14 3 0 52
            red_wool -3 1.12 -4 3.4 0.14 3 0 -52
            dark_oak_log[axis=x] -3 2.25 -3 3.7 0.18 0.18
            gray_wool 3.2 1 -1.9 3 0.14 2.7 0 52
            gray_wool 3.2 1 -3.7 3 0.14 2.7 0 -52
            dark_oak_log[axis=x] 3.2 2 -2.8 3.3 0.18 0.18
            dark_oak_log -5 0 1.4 0.5 2.6 0.5 0 -6
            dark_oak_log -4.8 0 2.1 0.5 2.9 0.5 20 -4
            dark_oak_log -4.4 0 2.8 0.5 2.5 0.5 40 -6
            dark_oak_log -3.9 0 3.4 0.5 2.8 0.5 10 -5
            dark_oak_log 5 0 1.4 0.5 2.7 0.5 0 -5
            dark_oak_log 4.8 0 2.1 0.5 2.4 0.5 30 -6
            dark_oak_log 4.4 0 2.8 0.5 2.9 0.5 15 -4
            dark_oak_log 3.9 0 3.4 0.5 2.6 0.5 50 -5
            dark_oak_fence -1.1 0 -3 1 3.6 1
            red_banner[rotation=0] -1.1 2 -2.9 1.7 1.8 1.7
            dark_oak_fence 1.1 0 -3 1 3.6 1
            red_banner[rotation=0] 1.1 2 -2.9 1.7 1.8 1.7
            spruce_log[axis=x] 0.2 0 2.2 2.2 0.5 0.5 8
            barrel[facing=up] -2.4 0 1.2 0.95 1.05 0.95 10
            spruce_planks 2.5 0 1 1 0.95 1 -14
            """),
    CAGE(3.2, 2.9, """
            spruce_planks 0 0 0 3.1 0.08 3.1
            dark_oak_log -1.5 0 -1.5 0.28 2.7 0.28
            dark_oak_log 1.5 0 -1.5 0.28 2.7 0.28
            dark_oak_log -1.5 0 1.5 0.28 2.7 0.28
            dark_oak_log 1.5 0 1.5 0.28 2.7 0.28
            iron_bars[east=true,west=true] -0.75 0 -1.5 1.4 2.6 1
            iron_bars[east=true,west=true] 0.75 0 -1.5 1.4 2.6 1
            iron_bars[north=true,south=true] -1.5 0 -0.75 1 2.6 1.4
            iron_bars[north=true,south=true] -1.5 0 0.75 1 2.6 1.4
            iron_bars[north=true,south=true] 1.5 0 -0.75 1 2.6 1.4
            iron_bars[north=true,south=true] 1.5 0 0.75 1 2.6 1.4
            iron_bars[east=true,west=true] -0.95 0 1.5 1 2.6 1
            dark_oak_log[axis=x] 0 2.6 -1.5 3.3 0.24 0.24
            dark_oak_log[axis=x] 0 2.6 0 3.3 0.24 0.24
            dark_oak_log[axis=x] 0 2.6 1.5 3.3 0.24 0.24
            lantern[hanging=true] 0.2 1.95 0 0.7 0.7 0.7
            """),
    ROADBLOCK(4, 2, """
            spruce_log[axis=x] 0 0.7 0 4.4 0.4 0.4 0
            spruce_log -1.5 0 0 0.3 1.9 0.3 0 32
            spruce_log -1.5 0 0 0.3 1.9 0.3 0 -32
            spruce_log 1.5 0 0 0.3 1.9 0.3 0 32
            spruce_log 1.5 0 0 0.3 1.9 0.3 0 -32
            spruce_log 0 0 0 0.3 1.8 0.3 0 32
            spruce_log 0 0 0 0.3 1.8 0.3 0 -32
            cobblestone -0.7 0 0.8 0.8 0.6 0.7 25
            barrel[facing=east] 0.9 0 0.9 1 0.8 0.8 -20
            red_banner[rotation=0] 2.5 0 0 1.4 1.5 1.4
            """),
    MARKER_BROKEN(2.2, 1.6, """
            cobblestone 0 0 0 1.3 0.3 1.3
            stone_bricks 0 0.3 0 0.85 0.6 0.85 0
            cracked_stone_bricks 0.05 0.85 0 0.7 0.5 0.7 12 9
            cracked_stone_bricks 1.15 0 0.45 0.8 0.65 0.75 30 18
            chiseled_stone_bricks -0.55 0 1.15 0.75 0.7 0.7 -25 24
            cobblestone -1.05 0 -0.35 0.45 0.35 0.4 50
            mossy_cobblestone 0.6 0 -1 0.4 0.3 0.4 15
            spruce_fence -0.9 0 0.55 0.9 1.6 0.9 0 26
            """),
    MARKER(1.7, 3, """
            cobblestone 0 0 0 1.3 0.3 1.3
            stone_bricks 0 0.3 0 0.85 0.8 0.85
            chiseled_stone_bricks 0 1.1 0 0.8 0.8 0.8
            stone_bricks 0 1.9 0 0.95 0.15 0.95
            lantern 0 2.05 0 1 1 1
            spruce_planks 0.75 1.35 0 0.9 0.28 0.1
            """),
    WATER_BARREL_LEAKING(2.2, 1.9, """
            light_blue_stained_glass 0.45 0 0.65 1.9 0.04 1.5 20
            spruce_log[axis=x] 0 0 -0.4 1.7 0.3 0.3
            spruce_log[axis=x] 0 0 0.4 1.7 0.3 0.3
            barrel[facing=up] 0 0.3 0 1.4 1.5 1.4 8
            light_blue_stained_glass 0.35 0.3 0.75 0.16 0.6 0.1
            light_blue_stained_glass -0.3 0.3 0.75 0.1 0.9 0.1
            spruce_planks 1.25 0 -0.2 1.1 0.1 0.3 40
            cauldron -1.1 0 0.8 0.65 0.6 0.65 15
            """),
    WATER_BARREL(2.2, 1.9, """
            spruce_log[axis=x] 0 0 -0.4 1.7 0.3 0.3
            spruce_log[axis=x] 0 0 0.4 1.7 0.3 0.3
            barrel[facing=up] 0 0.3 0 1.4 1.5 1.4 8
            iron_block 0 0.65 0 1.44 0.1 1.44 8
            iron_block 0 1.35 0 1.44 0.1 1.44 8
            water_cauldron[level=3] -1.1 0 0.8 0.65 0.6 0.65 15
            """),
    PLANKS_SCATTERED(2.8, 1.3, """
            oak_planks 0 0 0 2.4 0.14 0.4 25
            oak_planks 0.3 0.14 0.3 2.3 0.14 0.4 -30
            oak_planks -0.4 0.28 -0.2 2.4 0.14 0.4 70
            oak_planks 0.6 0.1 -0.7 2.2 0.14 0.4 100 0
            oak_planks -0.9 0 0.9 2.1 0.14 0.4 -10
            oak_planks 0.2 0.42 0 2.2 0.14 0.4 -60
            stripped_oak_log[axis=x] -1 0 -0.9 0.9 0.8 0.8 15
            oak_planks -0.9 0.2 -0.9 0.35 2 0.12 20 35
            """),
    PLANKS(2.8, 1.4, """
            spruce_log[axis=z] -0.8 0 0 0.25 0.25 1.7
            spruce_log[axis=z] 0.8 0 0 0.25 0.25 1.7
            oak_planks 0 0.25 -0.5 2.5 0.24 0.45
            oak_planks 0 0.25 0 2.5 0.24 0.45
            oak_planks 0 0.25 0.5 2.5 0.24 0.45
            oak_planks 0.05 0.51 -0.5 2.5 0.24 0.45
            oak_planks 0.05 0.51 0 2.5 0.24 0.45
            oak_planks 0.05 0.51 0.5 2.5 0.24 0.45
            oak_planks 0 0.77 -0.25 2.5 0.24 0.45
            oak_planks 0 0.77 0.25 2.5 0.24 0.45
            """),
    VIEWPOINT(2.4, 3.8, """
            cobblestone 0 0 0 1.5 0.35 1.5 45
            cobblestone 0 0.35 0 1 0.3 1 20
            spruce_fence 0 0.6 0 1 3.2 1
            yellow_wool 0.6 2.9 0 1.1 0.75 0.08
            yellow_wool 1.3 3.05 0.04 0.5 0.45 0.08
            lantern 0.65 0.2 0.75 0.8 0.8 0.8
            barrel[facing=up] -0.95 0 0.6 0.7 0.75 0.7 20
            """),
    MAP_TABLE(2.6, 2, """
            cartography_table 0 0 0 1.4 1.15 1.4 0
            white_wool 0.1 1.15 0 1.1 0.03 0.85 14
            lantern -0.45 1.15 -0.4 0.8 0.8 0.8
            spruce_log 1.4 0 0.5 0.55 0.6 0.55
            spruce_log -1.35 0 0.65 0.55 0.6 0.55
            barrel[facing=up] -1.2 0 -0.8 0.8 0.9 0.8 25
            yellow_wool -1.25 0.9 -0.8 0.2 0.18 0.7 20
            spruce_fence 1.2 0 -0.9 1 2.6 1
            yellow_wool 1.65 1.9 -0.9 0.8 0.55 0.08
            """),
    TREASURE(2.4, 1.6, """
            chest[facing=south] 0 0 0 1.6 1.6 1.6 0
            barrel[facing=up] -1.3 0 -0.35 0.85 0.95 0.85 20
            spruce_planks 1.35 0 -0.3 0.85 0.8 0.85 -15
            brown_wool 1.3 0.8 -0.3 0.55 0.45 0.45 25
            white_wool -1.1 0 0.7 0.6 0.45 0.5 -20
            lantern 1.05 0 0.7 0.8 0.8 0.8
            """),
    FREIGHT(3.6, 2.2, """
            spruce_planks 0 0.55 0 3 0.14 1.7 0 6
            spruce_planks 0 0.65 -0.85 3 0.5 0.1 0 6
            spruce_planks 0 0.6 0.85 3 0.5 0.1 0 6
            dark_oak_log[axis=z] -1 0 -1.05 1 1 0.16
            dark_oak_log[axis=z] 1 0 -1.05 1 1 0.16
            dark_oak_log[axis=z] -1 0 1.05 1 1 0.16
            dark_oak_log[axis=z] 1.5 0 1.7 1 0.95 0.16 30 65
            chest[facing=south] -0.7 0.7 0 1.15 1.15 1.15 4
            barrel[facing=up] 0.35 0.7 -0.25 0.85 0.95 0.85 20
            hay_block 1.05 0.7 0.1 0.7 0.6 0.9 10
            brown_wool -1.9 0 1.3 0.6 0.45 0.5 -20
            spruce_log[axis=x] 2.2 0.3 0 1.6 0.14 0.14 0
            """),
    MEETING_POINT(3, 3.8, """
            campfire[lit=true] 0.9 0 0.9 1.1 1.1 1.1 20
            spruce_log[axis=x] 0.9 0 2.1 1.8 0.5 0.5 5
            spruce_log[axis=x] 2.2 0 0.8 1.6 0.5 0.5 85
            cobblestone -0.8 0 -0.8 1 0.35 1 20
            spruce_fence -0.8 0.3 -0.8 1 3.5 1
            green_wool -0.2 2.95 -0.8 1.1 0.75 0.08
            green_wool 0.5 3.1 -0.76 0.5 0.45 0.08
            barrel[facing=up] -1.5 0 0.4 0.85 0.95 0.85 15
            """);

    /** The bottom middle, the size, and the rotation in degrees around the height and around the width. */
    public record Part(String block, double x, double y, double z, double width, double height, double depth, double turn, double tilt) {

        static Part read(String line) {
            String[] words = line.trim().split("\\s+");
            double[] numbers = new double[8];
            for (int i = 1; i < words.length; i++) numbers[i - 1] = Double.parseDouble(words[i]);
            return new Part(words[0], numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5], numbers[6], numbers[7]);
        }

        public BlockData data() {
            return Bukkit.createBlockData(block);
        }
    }

    private final double width;
    private final double height;
    private final List<Part> parts;

    Scenery(double width, double height, String parts) {
        this.width = width;
        this.height = height;
        this.parts = parts.lines().map(Part::read).toList();
    }

    public static Scenery byName(String name) {
        return Arrays.stream(values()).filter(scenery -> scenery.toString().equalsIgnoreCase(name.trim())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("There is no scenery called '" + name + "'."));
    }

    static List<Part> of(Material block) {
        return List.of(new Part(block.getKey().toString(), 0, 0, 0, 1, 1, 1, 0, 0));
    }

    public double width() {
        return width;
    }

    public double height() {
        return height;
    }

    public List<Part> parts() {
        return parts;
    }

    /** As it is written in content. */
    @Override
    public String toString() {
        return name().toLowerCase(Locale.ROOT);
    }
}
