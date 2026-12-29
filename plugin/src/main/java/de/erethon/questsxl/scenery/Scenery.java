package de.erethon.questsxl.scenery;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Something that content can put into the world without changing it, built out of displayed blocks or a model of Daedalus. */
public final class Scenery {

    /** The bottom middle, the size, and the rotation in degrees around the height and around the width. */
    public record Part(String block, double x, double y, double z, double width, double height, double depth, double turn, double tilt) {

        /** Reads "block x y z", optionally followed by the size, the turn and the tilt. */
        static Part read(String line) {
            String[] words = line.trim().split("\\s+");
            if (words.length < 4 || words.length > 9) throw new IllegalArgumentException("Expected a block and its place instead of '" + line + "'.");
            double[] numbers = {0, 0, 0, 1, 1, 1, 0, 0};
            for (int i = 1; i < words.length; i++) numbers[i - 1] = Double.parseDouble(words[i]);
            return new Part(words[0], numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5], numbers[6], numbers[7]);
        }

        public BlockData data() {
            return Bukkit.createBlockData(block);
        }
    }

    record Shape(double width, double height, @NotNull List<Part> parts) {
    }

    private final String id;
    private final boolean model;
    private volatile Shape shape;

    Scenery(@NotNull String id, @NotNull Shape shape, boolean model) {
        this.id = id;
        this.shape = shape;
        this.model = model;
    }

    /** @throws IllegalArgumentException if there is none with this name */
    public static @NotNull Scenery byName(@NotNull String name) {
        return QuestsXL.get().getSceneryLibrary().get(name);
    }

    static List<Part> of(Material block) {
        return List.of(new Part(block.getKey().toString(), 0, 0, 0, 1, 1, 1, 0, 0));
    }

    /** Loaded content keeps this object, so it shows the new version from then on. */
    void change(@NotNull Shape shape) {
        this.shape = shape;
    }

    public @NotNull String id() {
        return id;
    }

    /** Whether it is a model of Daedalus and not built of blocks. */
    public boolean isModel() {
        return model;
    }

    public double width() {
        return shape.width();
    }

    public double height() {
        return shape.height();
    }

    @NotNull Shape shape() {
        return shape;
    }

    public @NotNull List<Part> parts() {
        return shape.parts();
    }
}
