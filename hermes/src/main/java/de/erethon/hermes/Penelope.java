package de.erethon.hermes;

import org.bukkit.configuration.ConfigurationSection;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Runs the program that merges maps. It needs a lot of memory for a short time, so it is a process of its own. */
final class Penelope {

    static final class Failed extends IOException {
        Failed(String message) {
            super(message);
        }
    }

    private static final int LAST_LINES = 12;

    private final Path tool, worldPainter, server;
    private final String memory, exportMemory;
    private volatile Process running;

    /** @param server the folder with the versions and libraries of the server */
    Penelope(Path plugins, Path server, ConfigurationSection config) {
        String folder = config.getString("mapUpdates.tool", "").trim();
        tool = folder.isEmpty() ? plugins.resolve("Hermes/penelope") : Path.of(folder);
        worldPainter = tool.resolve("worldpainter");
        memory = config.getString("mapUpdates.memory", "4g");
        exportMemory = config.getString("mapUpdates.exportMemory", "6g");
        this.server = server.toAbsolutePath().normalize();
    }

    boolean isInstalled() {
        return hasJars(tool) && hasJars(worldPainter);
    }

    private static boolean hasJars(Path folder) {
        if (!Files.isDirectory(folder)) return false;
        try (Stream<Path> files = Files.list(folder)) {
            return files.anyMatch(file -> file.toString().endsWith(".jar"));
        } catch (IOException e) {
            return false;
        }
    }

    /** The options for a merge. Everything outside of the regions gets the new map with the first update that has it. */
    List<String> merge(MapUpdateStore store, MapUpdateStore.Update update, Path world, Path plugins, Path out, boolean preview) throws IOException {
        List<String> options = new ArrayList<>(List.of("merge", "--old", store.map(update.oldMap).toString(), "--new", store.map(update.newMap).toString(),
                "--world", world.toString(), "--regions", plugins.resolve("Factions/regions").toString(), "--content", plugins.toString(),
                "--server", server.toString(), "--worldpainter", worldPainter.toAbsolutePath().toString(), "--export-memory", exportMemory,
                "--work", store.folder(update.id).resolve("work").toString(), "--rest", "no", "--out", out.toString()));
        String outside = store.origin().ofOutside();
        if (!update.newMap.equals(outside)) {
            options.addAll(List.of("--outside", store.map(outside).toString(), "--outside-work", store.outside(outside, update.newMap).toString(),
                    "--outside-write", preview ? "no" : "yes"));
        }
        for (String region : update.regions) options.addAll(List.of("--region", region));
        for (MapUpdateStore.Zone zone : update.zones) options.addAll(List.of(zone.keep() ? "--keep" : "--take", zone.option()));
        return options;
    }

    /**
     * Waits until the program is done.
     *
     * @param processors how many it may use, the server may need the others
     * @param progress gets every line that the program writes
     */
    void run(List<String> options, int processors, int minutes, Consumer<String> progress) throws IOException, InterruptedException {
        boolean windows = File.separatorChar == '\\';
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString(),
                "-Djava.awt.headless=true", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Xmx" + memory,
                "-cp", tool.toAbsolutePath() + File.separator + "*", "de.erethon.penelope.Main"));
        command.addAll(options);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        // Also reaches the programs that it starts itself
        builder.environment().put("JAVA_TOOL_OPTIONS", "-XX:ActiveProcessorCount=" + Math.max(1, processors));
        Process process = builder.start();
        running = process;
        Thread watch = Thread.ofVirtual().start(() -> {
            try {
                if (!process.waitFor(minutes, TimeUnit.MINUTES)) kill(process);
            } catch (InterruptedException ignored) {
                // The program is done
            }
        });
        List<String> last = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.startsWith("Picked up JAVA_TOOL_OPTIONS")) continue;
                last.add(line);
                if (last.size() > LAST_LINES) last.removeFirst();
                progress.accept(line);
            }
            int exit = process.waitFor();
            if (exit != 0) throw new Failed(last.isEmpty() ? "The program stopped with code " + exit + "." : String.join("\n", last));
        } finally {
            watch.interrupt();
            kill(process);
            running = null;
        }
    }

    void stop() {
        Process process = running;
        if (process != null) kill(process);
    }

    private static void kill(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
