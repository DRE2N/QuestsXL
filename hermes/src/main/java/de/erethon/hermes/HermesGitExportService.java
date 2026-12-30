package de.erethon.hermes;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

public class HermesGitExportService {

    private static final int KEPT_PULL_BACKUPS = 10;
    private static final long FETCH_INTERVAL_MILLIS = 60_000;

    private final Hermes plugin;
    private final Path queueFile;
    private final Path pullBackups;
    private final List<ContentSync.Target> syncTargets;
    /** Fetching takes a while, and publishing on the main thread must not wait for it. */
    private final Object fetchLock = new Object();
    /**
     * Guards git-dirty.yml and is only held to read or write it. Publishing runs on the main thread and only needs this one,
     * while a push or pull holds the lock of the service for as long as the network and the files take.
     */
    private final Object queueLock = new Object();
    private long lastFetch;
    private ContentSync contentSync;
    private String contentSyncEmail;

    public HermesGitExportService(Hermes plugin) {
        this.plugin = plugin;
        this.queueFile = plugin.getDataFolder().toPath().resolve("git-dirty.yml");
        this.pullBackups = plugin.getDataFolder().toPath().resolve("web-backups").resolve("pulls");
        this.syncTargets = java.util.Arrays.stream(HermesContentType.values())
                .filter(type -> type != HermesContentType.TRANSLATIONS)
                .map(type -> {
                    Path livePath = liveSyncPath(type);
                    return livePath == null
                            ? null
                            : new ContentSync.Target(type.gitPath(""), livePath.toAbsolutePath().normalize(),
                                    // Hephaestus saves all items when the server stops
                                    type == HermesContentType.HEPHAESTUS_ITEMS);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    public List<Map<String, Object>> markDirty(HermesContentType type, String itemPath, Path livePath, boolean deleted) {
        return markDirtyPath(type.gitPath(itemPath), livePath, deleted);
    }

    public List<Map<String, Object>> markDirtyPath(String gitPath, Path livePath, boolean deleted) {
        if (!enabled()) {
            return List.of();
        }
        try {
            DirtyEntry entry = new DirtyEntry(gitPath, livePath == null ? "" : livePath.toAbsolutePath().toString(), deleted, Instant.now().toString());
            updateQueue(queue -> queue.entries.put(gitPath, entry));
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Git queue failed", e, gitPath));
        }
    }

    public Map<String, Object> status() {
        DirtyQueue queue = readQueueSafely();
        List<Map<String, Object>> errors = new ArrayList<>();
        boolean configured = configured();
        if (enabled() && !configured) {
            errors.add(error("Git not configured", "Set repoUrl, branch, and token before using Git integration.", "Hermes git"));
        }
        return statusDto(queue, errors);
    }

    public synchronized Map<String, Object> updateConfig(Map<String, String> values) {
        ConfigurationSection git = config();
        setIfPresent(git, values, "enabled");
        setIfPresent(git, values, "repoUrl");
        setIfPresent(git, values, "branch");
        setIfPresent(git, values, "token");
        setIfPresent(git, values, "authorName");
        setIfPresent(git, values, "authorEmail");
        setIfPresent(git, values, "clonePath");
        plugin.saveConfig();
        plugin.reloadConfig();
        return status();
    }

    /** @param fetch whether to ask the repository even if that was done just now */
    public CompletableFuture<Map<String, Object>> refresh(boolean fetch) {
        return CompletableFuture.supplyAsync(() -> {
            fetchForStatus(fetch);
            synchronized (this) {
                Map<String, Object> status = new LinkedHashMap<>(status());
                addFoundFiles(status, readQueueSafely());
                return status;
            }
        });
    }

    private void fetchForStatus(boolean force) {
        if (!configured() || !Files.exists(clonePath().resolve(".git"))) return;
        synchronized (fetchLock) {
            if (!force && System.currentTimeMillis() - lastFetch < FETCH_INTERVAL_MILLIS) return;
            lastFetch = System.currentTimeMillis();
            try (Git git = Git.open(clonePath().toFile())) {
                fetch(git);
            } catch (Throwable e) {
                plugin.getLogger().log(Level.WARNING, "Could not fetch from Git, the changed files are compared with an older state.", e);
            }
        }
    }

    /** Files also get to the server by other ways than the web editor, so nothing has queued them. */
    private void addFoundFiles(Map<String, Object> status, DirtyQueue queue) {
        if (!enabled() || !Files.exists(clonePath().resolve(".git"))) return;
        try (Git git = Git.open(clonePath().toFile())) {
            resetToFetched(git);
            List<Object> files = new ArrayList<>((List<?>) status.get("dirtyFiles"));
            for (ContentSync.Difference file : compare(git, queue)) {
                if (!file.unsaved() || queue.entries.containsKey(file.path())) continue;
                files.add(Map.of("path", file.path(), "livePath", file.live().toString(), "deleted", false, "changedInGit", file.changedInGit()));
            }
            status.put("dirtyFiles", files);
        } catch (Throwable e) {
            plugin.getLogger().log(Level.WARNING, "Could not look for files that are not in Git.", e);
        }
    }

    private List<ContentSync.Difference> compare(Git git, DirtyQueue queue) throws Exception {
        String email = configString("authorEmail", "hermes@erethon.de");
        if (contentSync == null || !email.equals(contentSyncEmail)) {
            contentSync = new ContentSync(email);
            contentSyncEmail = email;
        }
        List<ContentSync.Target> targets = new ArrayList<>(syncTargets);
        Path pluginsRoot = plugin.getDataFolder().toPath().toAbsolutePath().normalize().getParent();
        // Other plugins have language files too, only those that are in Git belong to us.
        for (String path : contentSync.knownPaths(git, queue.lastPullCommit)) {
            if (!isTranslationFile(Path.of(path)) || syncTargets.stream().anyMatch(target -> path.startsWith(target.gitPath()))) continue;
            Path live = pluginsRoot.resolve(path).normalize();
            if (live.startsWith(pluginsRoot)) targets.add(new ContentSync.Target(path, live, false));
        }
        Map<String, Boolean> queued = new LinkedHashMap<>();
        for (DirtyEntry entry : queue.entries.values()) queued.put(entry.gitPath(), entry.deleted());
        return contentSync.compare(git, queue.lastPullCommit, targets, queued);
    }

    public Map<String, Object> clearQueue() {
        return statusDto(updateQueue(queue -> {
            queue.entries.clear();
            queue.lastError = "";
        }), List.of());
    }

    public CompletableFuture<Map<String, Object>> push(String commitMessage, String authorName) {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (this) {
                DirtyQueue queue = readQueueSafely();
                if (!enabled()) {
                    return statusDto(queue, List.of(error("Git disabled", "Enable Hermes git export before pushing.", "Hermes git")));
                }
                if (!configured()) {
                    return statusDto(queue, List.of(error("Git not configured", "Set repoUrl, branch, and token before pushing.", "Hermes git")));
                }
                try (Git git = ensureClone()) {
                    resetToRemote(git);
                    List<DirtyEntry> files = new ArrayList<>(queue.entries.values());
                    for (ContentSync.Difference file : compare(git, queue)) {
                        // Nobody has decided yet whose version of a file wins if it was changed in Git as well. The next pull asks.
                        if (!file.unsaved() || file.changedInGit() || queue.entries.containsKey(file.path())) continue;
                        files.add(new DirtyEntry(file.path(), file.live().toString(), false, ""));
                    }
                    for (DirtyEntry entry : files) {
                        Path target = clonePath().resolve(entry.gitPath()).normalize();
                        if (!target.startsWith(clonePath().normalize())) {
                            throw new IllegalArgumentException("Invalid git path: " + entry.gitPath());
                        }
                        if (entry.deleted()) {
                            Files.deleteIfExists(target);
                            continue;
                        }
                        Path source = Path.of(entry.livePath());
                        if (!Files.exists(source)) {
                            Files.deleteIfExists(target);
                            continue;
                        }
                        Files.createDirectories(target.getParent());
                        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    git.add().addFilepattern(".").call();
                    git.add().addFilepattern(".").setUpdate(true).call();
                    Status status = git.status().call();
                    if (status.isClean()) {
                        return statusDto(updateQueue(current -> {
                            removeDone(current.entries, queue.entries.values());
                            current.lastError = "";
                        }), List.of());
                    }
                    Instant now = Instant.now();
                    String message = commitMessage(commitMessage, now);
                    String resolvedAuthor = authorName == null || authorName.isBlank()
                            ? configString("authorName", "Hermes")
                            : authorName.trim() + " and Hermes";
                    ObjectId commit = git.commit()
                            .setMessage(message)
                            .setAuthor(resolvedAuthor, configString("authorEmail", "hermes@erethon.de"))
                            .call()
                            .getId();
                    git.push()
                            .setCredentialsProvider(credentials())
                            .call();
                    return statusDto(updateQueue(current -> {
                        removeDone(current.entries, queue.entries.values());
                        current.lastCommit = commit.name();
                        current.lastPushAt = now.toString();
                        current.lastError = "";
                    }), List.of());
                } catch (Throwable e) {
                    return statusDto(saveError(queue, e), List.of(exceptionError("Git push failed", e, "Hermes git")));
                }
            }
        });
    }

    /** What a pull would do, without doing it. */
    public CompletableFuture<Map<String, Object>> previewPull() {
        return withRemote("Git preview failed", (git, queue) -> {
            Map<String, Object> result = statusDto(queue, List.of());
            List<ContentSync.Difference> differences = compare(git, queue);
            result.put("unsaved", differences.stream().filter(ContentSync.Difference::unsaved).map(file -> Map.of(
                    "path", file.path(),
                    "change", !file.onServer() ? "deleted" : file.source() == null ? "new" : "changed",
                    "changedInGit", file.changedInGit(),
                    "replaceable", file.adopted())).toList());
            result.put("incoming", differences.stream().filter(file -> !file.unsaved() && file.isTakenOver(false)).map(file -> Map.of(
                    "path", file.path(),
                    "change", file.source() == null ? "deleted" : file.onServer() ? "changed" : "new")).toList());
            return result;
        });
    }

    /** @param replaceUnsaved whether files that Git never had are replaced as well, instead of waiting for the next push */
    public CompletableFuture<Map<String, Object>> pullToServer(boolean replaceUnsaved) {
        return withRemote("Git pull failed", (git, queue) -> {
            List<ContentSync.Difference> files = compare(git, queue).stream().filter(file -> file.isTakenOver(replaceUnsaved)).toList();
            Instant now = Instant.now();
            Path backup = pullBackups.resolve(now.toString().replace(':', '-'));
            ContentSync.takeOver(files, backup);
            Files.writeString(backup.resolve("previous-commit.txt"), queue.lastPullCommit);
            deleteOldPullBackups();
            ObjectId head = git.getRepository().resolve("HEAD");
            DirtyQueue updated = updateQueue(current -> {
                if (replaceUnsaved) removeDone(current.entries, queue.entries.values());
                current.lastPullAt = now.toString();
                current.lastPullCommit = head == null ? "" : head.name();
                current.lastError = "";
            });
            Map<String, Object> result = statusDto(updated, List.of());
            addFoundFiles(result, updated);
            return result;
        });
    }

    public CompletableFuture<Map<String, Object>> undoPull() {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (this) {
                DirtyQueue queue = readQueueSafely();
                try {
                    Path backup = latestPullBackup();
                    if (backup == null) return statusDto(queue, List.of(error("Nothing to undo", "There is no pull that could be undone.", "Hermes git")));
                    List<String> skipped = ContentSync.undo(backup, queue.entries.keySet());
                    Path previous = backup.resolve("previous-commit.txt");
                    String previousCommit = Files.exists(previous) ? Files.readString(previous) : queue.lastPullCommit;
                    DirtyQueue updated = updateQueue(current -> current.lastPullCommit = previousCommit);
                    Map<String, Object> result = statusDto(updated, List.of());
                    result.put("skipped", skipped);
                    addFoundFiles(result, updated);
                    return result;
                } catch (Throwable e) {
                    return statusDto(queue, List.of(exceptionError("Undo failed", e, "Hermes git")));
                }
            }
        });
    }

    private boolean canUndoPull() {
        try {
            return latestPullBackup() != null;
        } catch (Exception e) {
            return false;
        }
    }

    private Path latestPullBackup() throws Exception {
        List<Path> backups = pullBackupsByAge();
        return backups.isEmpty() || !ContentSync.canUndo(backups.getLast()) ? null : backups.getLast();
    }

    private void deleteOldPullBackups() throws Exception {
        List<Path> backups = pullBackupsByAge();
        for (Path backup : backups.subList(0, Math.max(0, backups.size() - KEPT_PULL_BACKUPS))) deleteTree(backup);
    }

    private List<Path> pullBackupsByAge() throws Exception {
        if (!Files.isDirectory(pullBackups)) return List.of();
        try (var stream = Files.list(pullBackups)) {
            return stream.filter(Files::isDirectory).sorted().toList();
        }
    }

    private interface RemoteAction {
        Map<String, Object> run(Git git, DirtyQueue queue) throws Exception;
    }

    private CompletableFuture<Map<String, Object>> withRemote(String failure, RemoteAction action) {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (this) {
                DirtyQueue queue = readQueueSafely();
                if (!enabled()) {
                    return statusDto(queue, List.of(error("Git disabled", "Enable Hermes git export before pulling.", "Hermes git")));
                }
                if (!configured()) {
                    return statusDto(queue, List.of(error("Git not configured", "Set repoUrl, branch, and token before pulling.", "Hermes git")));
                }
                try (Git git = ensureClone()) {
                    resetToRemote(git);
                    return action.run(git, queue);
                } catch (Throwable e) {
                    return statusDto(saveError(queue, e), List.of(exceptionError(failure, e, "Hermes git")));
                }
            }
        });
    }

    private String commitMessage(String requested, Instant timestamp) {
        String base = requested == null ? "" : requested.trim();
        if (base.isBlank()) {
            base = "Content changes";
        }
        return base + " - Hermes Content Update " + timestamp;
    }

    private Git ensureClone() throws Exception {
        Path clone = clonePath();
        Files.createDirectories(clone.getParent());
        if (Files.exists(clone.resolve(".git"))) {
            return Git.open(clone.toFile());
        }
        if (Files.exists(clone)) {
            try (var stream = Files.list(clone)) {
                if (stream.findAny().isPresent()) {
                    throw new IllegalStateException("Git clone path exists and is not an empty git repository: " + clone);
                }
            }
        }
        return Git.cloneRepository()
                .setURI(configString("repoUrl", ""))
                .setBranch(configString("branch", "dev"))
                .setDirectory(clone.toFile())
                .setCredentialsProvider(credentials())
                .call();
    }

    private void resetToRemote(Git git) throws Exception {
        fetch(git);
        resetToFetched(git);
    }

    private void fetch(Git git) throws Exception {
        synchronized (fetchLock) {
            git.fetch().setCredentialsProvider(credentials()).call();
        }
    }

    private void resetToFetched(Git git) throws Exception {
        String branch = configString("branch", "dev");
        ObjectId fetched = git.getRepository().resolve("origin/" + branch);
        if (fetched != null && fetched.equals(git.getRepository().resolve("HEAD")) && branch.equals(git.getRepository().getBranch()) && git.status().call().isClean()) return;
        if (branchExists(git, branch)) {
            git.checkout().setName(branch).call();
        } else {
            git.checkout().setName(branch).setCreateBranch(true).setStartPoint("origin/" + branch).call();
        }
        git.reset().setMode(ResetCommand.ResetType.HARD).setRef("origin/" + branch).call();
        git.clean().setCleanDirectories(true).setIgnore(false).call();
    }

    private boolean branchExists(Git git, String branch) throws Exception {
        return git.branchList().call().stream().anyMatch(ref -> ref.getName().endsWith("/" + branch));
    }

    private Path liveSyncPath(HermesContentType type) {
        File rootFile = type.root();
        if (rootFile == null) {
            return null;
        }
        Path root = rootFile.toPath();
        return switch (type) {
            case HEPHAESTUS_JOBS -> root.resolve("jobs.yml");
            case HEPHAESTUS_VANILLA_RECIPES -> root.resolve("vanilla_recipes.yml");
            default -> root;
        };
    }

    private boolean isTranslationFile(Path path) {
        String name = path.getFileName().toString();
        return name.equalsIgnoreCase("english.yml") || name.equalsIgnoreCase("german.yml");
    }

    private void deleteTree(Path target) throws Exception {
        if (!Files.exists(target)) {
            return;
        }
        List<Path> paths;
        try (var stream = Files.walk(target)) {
            paths = stream.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : paths) {
            Files.deleteIfExists(path);
        }
    }

    private UsernamePasswordCredentialsProvider credentials() {
        return new UsernamePasswordCredentialsProvider(configString("token", ""), "");
    }

    private Map<String, Object> statusDto(DirtyQueue queue, List<Map<String, Object>> errors) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("enabled", enabled());
        dto.put("configured", configured());
        dto.put("repoUrl", configString("repoUrl", ""));
        dto.put("branch", configString("branch", "dev"));
        dto.put("authorName", configString("authorName", "Hermes"));
        dto.put("authorEmail", configString("authorEmail", "hermes@erethon.de"));
        dto.put("clonePath", configString("clonePath", "git-export"));
        dto.put("dirtyFiles", queue.entries.values().stream().map(entry -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", entry.gitPath());
            row.put("livePath", entry.livePath());
            row.put("deleted", entry.deleted());
            row.put("updatedAt", entry.updatedAt());
            return row;
        }).toList());
        dto.put("lastPushAt", queue.lastPushAt);
        dto.put("lastCommit", queue.lastCommit);
        dto.put("lastPullAt", queue.lastPullAt);
        dto.put("lastPullCommit", queue.lastPullCommit);
        dto.put("lastError", queue.lastError);
        dto.put("canUndoPull", canUndoPull());
        dto.put("errors", errors);
        dto.put("warnings", List.of());
        return dto;
    }

    /** Changes what is in the file now, which may be more than a push or pull knew when it started. */
    private DirtyQueue updateQueue(Consumer<DirtyQueue> change) {
        synchronized (queueLock) {
            DirtyQueue queue = readQueue();
            change.accept(queue);
            writeQueue(queue);
            return queue;
        }
    }

    /** Takes out what was pushed or replaced. A file that was published again in the meantime stays. */
    static void removeDone(Map<String, DirtyEntry> entries, Collection<DirtyEntry> done) {
        for (DirtyEntry entry : done) entries.remove(entry.gitPath(), entry);
    }

    private DirtyQueue saveError(DirtyQueue known, Throwable error) {
        String message = error.getMessage() == null ? error.toString() : error.getMessage();
        try {
            return updateQueue(queue -> queue.lastError = message);
        } catch (Throwable e) {
            plugin.getLogger().warning("Failed to write Hermes git queue: " + e.getMessage());
            known.lastError = message;
            return known;
        }
    }

    private DirtyQueue readQueueSafely() {
        try {
            synchronized (queueLock) {
                return readQueue();
            }
        } catch (Throwable e) {
            DirtyQueue queue = new DirtyQueue();
            queue.lastError = e.getMessage() == null ? e.toString() : e.getMessage();
            return queue;
        }
    }

    private DirtyQueue readQueue() {
        DirtyQueue queue = new DirtyQueue();
        if (!Files.exists(queueFile)) {
            return queue;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(queueFile.toFile());
        queue.lastPushAt = yaml.getString("lastPushAt", "");
        queue.lastCommit = yaml.getString("lastCommit", "");
        queue.lastPullAt = yaml.getString("lastPullAt", "");
        queue.lastPullCommit = yaml.getString("lastPullCommit", "");
        queue.lastError = yaml.getString("lastError", "");
        ConfigurationSection entries = yaml.getConfigurationSection("entries");
        if (entries != null) {
            for (String key : entries.getKeys(false)) {
                String path = entries.getString(key + ".path", key);
                queue.entries.put(path, new DirtyEntry(
                        path,
                        entries.getString(key + ".livePath", ""),
                        entries.getBoolean(key + ".deleted", false),
                        entries.getString(key + ".updatedAt", "")
                ));
            }
        }
        return queue;
    }

    private void writeQueue(DirtyQueue queue) {
        try {
            Files.createDirectories(queueFile.getParent());
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("lastPushAt", queue.lastPushAt);
            yaml.set("lastCommit", queue.lastCommit);
            yaml.set("lastPullAt", queue.lastPullAt);
            yaml.set("lastPullCommit", queue.lastPullCommit);
            yaml.set("lastError", queue.lastError);
            int index = 0;
            for (DirtyEntry entry : queue.entries.values()) {
                String key = "entries." + index++;
                yaml.set(key + ".path", entry.gitPath());
                yaml.set(key + ".livePath", entry.livePath());
                yaml.set(key + ".deleted", entry.deleted());
                yaml.set(key + ".updatedAt", entry.updatedAt());
            }
            yaml.save(queueFile.toFile());
        } catch (Exception e) {
            throw new IllegalStateException("Could not write git dirty queue", e);
        }
    }

    private boolean enabled() {
        return config().getBoolean("enabled", false);
    }

    private boolean configured() {
        return enabled()
                && !configString("repoUrl", "").isBlank()
                && !configString("branch", "").isBlank()
                && !configString("token", "").isBlank();
    }

    private Path clonePath() {
        String configured = configString("clonePath", "git-export");
        Path path = Path.of(configured);
        return path.isAbsolute() ? path : plugin.getDataFolder().toPath().resolve(path);
    }

    private ConfigurationSection config() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("git");
        return section == null ? plugin.getConfig().createSection("git") : section;
    }

    private String configString(String key, String fallback) {
        String value = config().getString(key, fallback);
        return value == null ? fallback : value;
    }

    private void setIfPresent(ConfigurationSection section, Map<String, String> values, String key) {
        if (!values.containsKey(key)) {
            return;
        }
        if (key.equals("enabled")) {
            section.set(key, Boolean.parseBoolean(values.get(key)));
        } else {
            section.set(key, values.get(key));
        }
    }

    private static Map<String, Object> error(String title, String message, String location) {
        return Map.of("title", title, "message", message == null ? "" : message, "location", location == null ? "" : location);
    }

    private static Map<String, Object> exceptionError(String title, Throwable throwable, String location) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("title", title);
        dto.put("message", throwable.getMessage() == null ? throwable.toString() : throwable.getMessage());
        dto.put("location", location == null ? "" : location);
        dto.put("hint", "");
        dto.put("stacktrace", stacktrace(throwable, 32));
        dto.put("stackPreview", stacktrace(throwable, 3));
        return dto;
    }

    private static String stacktrace(Throwable throwable, int maxLines) {
        StringWriter writer = new StringWriter();
        throwable.printStackTrace(new PrintWriter(writer));
        String[] lines = writer.toString().split("\\R");
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < Math.min(lines.length, maxLines); i++) {
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(lines[i]);
        }
        return builder.toString();
    }

    private static class DirtyQueue {
        private final Map<String, DirtyEntry> entries = new LinkedHashMap<>();
        private String lastPushAt = "";
        private String lastCommit = "";
        private String lastPullAt = "";
        private String lastPullCommit = "";
        private String lastError = "";
    }

    record DirtyEntry(String gitPath, String livePath, boolean deleted, String updatedAt) {
    }

}
