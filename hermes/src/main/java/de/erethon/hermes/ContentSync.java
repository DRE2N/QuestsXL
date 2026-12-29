package de.erethon.hermes;

import com.google.gson.Gson;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** Compares the content on the server with the repository, and takes over what is new in the repository. */
final class ContentSync {

    private static final String MANIFEST = "pull.json";
    private static final Gson GSON = new Gson();

    /**
     * @param gitPath a folder if it ends with a slash
     * @param rewritten the plugin writes these files itself, so that a different text does not mean that somebody edited it
     */
    record Target(String gitPath, Path live, boolean rewritten) {
    }

    /**
     * @param source the file in the clone, null if the repository doesn't have it
     * @param unsaved the server has something that a pull would lose
     * @param changedInGit somebody has changed it in the repository since the last pull
     * @param adopted whether the repository has anything of this kind of content
     */
    record Difference(String path, Path live, boolean onServer, Path source, boolean unsaved, boolean changedInGit, boolean rewritten, boolean adopted) {

        boolean isTakenOver(boolean replaceUnsaved) {
            if (unsaved) return replaceUnsaved && adopted;
            return replaceUnsaved || !rewritten || !onServer || changedInGit;
        }
    }

    /**
     * @param contents every version of every file that the repository ever had
     * @param changed files that were last changed by somebody else than Hermes since the last pull, null if there was none
     */
    private record History(ObjectId head, ObjectId lastPull, Map<String, ObjectId> latest, Map<String, Set<ObjectId>> contents, Set<String> changed) {
    }

    private record Fingerprint(long modified, long size, List<ObjectId> ids) {
    }

    private record Saved(String path, String live, boolean existed, String after, boolean rewritten) {
    }

    private record Manifest(List<Saved> files) {
    }

    private final String hermesEmail;
    private final Map<Path, Fingerprint> fingerprints = new HashMap<>();
    private History history;

    /** @param hermesEmail the author of commits that came from this server */
    ContentSync(String hermesEmail) {
        this.hermesEmail = hermesEmail;
    }

    /** All paths the repository has or had. */
    Set<String> knownPaths(Git git, String lastPull) throws IOException {
        return history(git, lastPull).contents().keySet();
    }

    /**
     * @param queued files that were edited in Hermes since the last push, and whether they were deleted
     */
    List<Difference> compare(Git git, String lastPull, List<Target> targets, Map<String, Boolean> queued) throws IOException {
        History history = history(git, lastPull);
        Path clone = git.getRepository().getWorkTree().toPath();
        List<Difference> differences = new ArrayList<>();
        for (Target target : targets) {
            Map<String, Path> live = liveFiles(target);
            Set<String> paths = new LinkedHashSet<>(live.keySet());
            boolean adopted = false;
            for (String path : history.latest().keySet()) {
                if (target.gitPath().endsWith("/") ? path.startsWith(target.gitPath()) : path.equals(target.gitPath())) {
                    paths.add(path);
                    adopted = true;
                }
            }
            for (String path : paths) {
                Path file = live.get(path);
                ObjectId latest = history.latest().get(path);
                List<ObjectId> ids = file == null ? List.of() : ids(file);
                if (latest != null && ids.contains(latest)) continue;
                Set<ObjectId> versions = history.contents().getOrDefault(path, Set.of());
                Boolean deletion = queued.get(path);
                boolean unsaved;
                if (file == null) {
                    unsaved = Boolean.TRUE.equals(deletion);
                } else {
                    unsaved = Boolean.FALSE.equals(deletion)
                            || ids.stream().noneMatch(versions::contains) && (!target.rewritten() || versions.isEmpty());
                }
                Path place = target.gitPath().endsWith("/") ? target.live().resolve(path.substring(target.gitPath().length())) : target.live();
                boolean changedInGit = history.changed() != null && history.changed().contains(path);
                differences.add(new Difference(path, place, file != null, latest == null ? null : clone.resolve(path), unsaved,
                        // Without an earlier pull it is unknown whether the repository is ahead
                        changedInGit || target.rewritten() && history.changed() == null, target.rewritten(), adopted));
            }
        }
        return differences;
    }

    private Map<String, Path> liveFiles(Target target) throws IOException {
        Map<String, Path> files = new TreeMap<>();
        if (!target.gitPath().endsWith("/")) {
            if (Files.isRegularFile(target.live())) files.put(target.gitPath(), target.live());
        } else if (Files.isDirectory(target.live())) {
            try (var stream = Files.walk(target.live())) {
                for (Path file : stream.filter(Files::isRegularFile).toList()) {
                    files.put(target.gitPath() + target.live().relativize(file).toString().replace('\\', '/'), file);
                }
            }
        }
        return files;
    }

    /** The ids that the file could have in Git, as line endings don't count. */
    private List<ObjectId> ids(Path file) throws IOException {
        long modified = Files.getLastModifiedTime(file).toMillis(), size = Files.size(file);
        Fingerprint known = fingerprints.get(file);
        if (known != null && known.modified() == modified && known.size() == size) return known.ids();
        byte[] bytes = Files.readAllBytes(file);
        List<ObjectId> ids = new ArrayList<>();
        ids.add(id(bytes));
        if (file.getFileName().toString().endsWith(".yml")) {
            String text = new String(bytes, StandardCharsets.ISO_8859_1).replace("\r\n", "\n");
            ids.add(id(text.getBytes(StandardCharsets.ISO_8859_1)));
            ids.add(id(text.replace("\n", "\r\n").getBytes(StandardCharsets.ISO_8859_1)));
        }
        fingerprints.put(file, new Fingerprint(modified, size, ids));
        return ids;
    }

    private static ObjectId id(byte[] bytes) {
        try (ObjectInserter.Formatter hasher = new ObjectInserter.Formatter()) {
            return hasher.idFor(Constants.OBJ_BLOB, bytes);
        }
    }

    private History history(Git git, String lastPull) throws IOException {
        Repository repository = git.getRepository();
        ObjectId head = repository.resolve(Constants.HEAD);
        ObjectId base = lastPull == null || lastPull.isBlank() ? null : repository.resolve(lastPull);
        if (history != null && Objects.equals(history.head(), head) && Objects.equals(history.lastPull(), base)) return history;
        Map<String, ObjectId> latest = new TreeMap<>();
        Map<String, Set<ObjectId>> contents = new HashMap<>();
        Set<String> changed = null;
        if (head != null) {
            try (TreeWalk tree = new TreeWalk(repository); RevWalk walk = new RevWalk(repository)) {
                tree.addTree(walk.parseCommit(head).getTree());
                tree.setRecursive(true);
                while (tree.next()) {
                    if (isFile(tree.getFileMode(0))) latest.put(tree.getPathString(), tree.getObjectId(0));
                }
            }
            try (RevWalk walk = new RevWalk(repository)) {
                walk.markStart(walk.parseCommit(head));
                for (RevCommit commit : walk) readChanges(repository, walk, commit, contents);
            }
            if (base != null && repository.getObjectDatabase().has(base)) {
                changed = new HashSet<>();
                Set<String> seen = new HashSet<>();
                try (RevWalk walk = new RevWalk(repository)) {
                    walk.markStart(walk.parseCommit(head));
                    walk.markUninteresting(walk.parseCommit(base));
                    for (RevCommit commit : walk) {
                        Map<String, Set<ObjectId>> files = new HashMap<>();
                        readChanges(repository, walk, commit, files);
                        boolean fromHere = commit.getAuthorIdent().getEmailAddress().equalsIgnoreCase(hermesEmail);
                        for (String path : files.keySet()) {
                            if (seen.add(path) && !fromHere) changed.add(path);
                        }
                    }
                }
            }
        }
        return history = new History(head, base, latest, contents, changed);
    }

    private static void readChanges(Repository repository, RevWalk walk, RevCommit commit, Map<String, Set<ObjectId>> contents) throws IOException {
        try (TreeWalk tree = new TreeWalk(repository)) {
            tree.addTree(commit.getTree());
            for (RevCommit parent : commit.getParents()) tree.addTree(walk.parseCommit(parent).getTree());
            if (commit.getParentCount() == 0) tree.addTree(new EmptyTreeIterator());
            tree.setRecursive(true);
            tree.setFilter(TreeFilter.ANY_DIFF);
            while (tree.next()) {
                Set<ObjectId> versions = contents.computeIfAbsent(tree.getPathString(), path -> new HashSet<>());
                if (isFile(tree.getFileMode(0))) versions.add(tree.getObjectId(0));
            }
        }
    }

    private static boolean isFile(FileMode mode) {
        return mode == FileMode.REGULAR_FILE || mode == FileMode.EXECUTABLE_FILE;
    }

    /** Brings the files to the state of the repository. Everything that is replaced or deleted goes into the backup first. */
    static void takeOver(List<Difference> differences, Path backup) throws IOException {
        List<Saved> saved = new ArrayList<>();
        for (Difference difference : differences) {
            if (difference.onServer()) copy(difference.live(), backup.resolve("files").resolve(difference.path()));
            saved.add(new Saved(difference.path(), difference.live().toString(), difference.onServer(),
                    difference.source() == null ? null : id(Files.readAllBytes(difference.source())).name(), difference.rewritten()));
        }
        Files.createDirectories(backup);
        Files.writeString(backup.resolve(MANIFEST), GSON.toJson(new Manifest(saved)));
        for (Difference difference : differences) {
            if (difference.source() == null) Files.deleteIfExists(difference.live());
            else copy(difference.source(), difference.live());
        }
    }

    static boolean canUndo(Path backup) {
        return Files.isRegularFile(backup.resolve(MANIFEST));
    }

    /**
     * @param queued files that were edited in Hermes since then
     * @return files that somebody has changed after the pull, they stay as they are
     */
    static List<String> undo(Path backup, Set<String> queued) throws IOException {
        Manifest manifest = GSON.fromJson(Files.readString(backup.resolve(MANIFEST)), Manifest.class);
        List<String> skipped = new ArrayList<>();
        for (Saved file : manifest.files()) {
            Path live = Path.of(file.live());
            String current = Files.isRegularFile(live) ? id(Files.readAllBytes(live)).name() : null;
            boolean edited = file.rewritten() ? queued.contains(file.path()) : !Objects.equals(current, file.after());
            if (edited) skipped.add(file.path());
            else if (file.existed()) copy(backup.resolve("files").resolve(file.path()), live);
            else Files.deleteIfExists(live);
        }
        Files.move(backup.resolve(MANIFEST), backup.resolve("undone.json"), StandardCopyOption.REPLACE_EXISTING);
        return skipped;
    }

    private static void copy(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }
}
