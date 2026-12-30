package de.erethon.hermes;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Review queue for community-written content. Authors submit drafts, editors approve (publish) or reject them.
 * Submissions are stored as one YAML file each in plugins/Hermes/review.
 */
public final class HermesReviewService {

    public enum Status { PENDING, APPROVED, REJECTED }

    private final Hermes plugin;
    private final HermesContentService contentService;
    private final File folder;
    private boolean enabled;
    private final Set<HermesContentType> allowedTypes = new HashSet<>();
    private final Set<String> forbiddenActions = new HashSet<>();
    /** Submissions that are approved right now, guarded by this. */
    private final Set<String> publishing = new HashSet<>();
    private int maxCurrencyAmount;
    private int maxItemAmount;
    private int maxPendingPerAuthor;

    public HermesReviewService(Hermes plugin, HermesContentService contentService, ConfigurationSection config) {
        this.plugin = plugin;
        this.contentService = contentService;
        this.folder = new File(plugin.getDataFolder(), "review");
        ConfigurationSection section = config == null ? null : config.getConfigurationSection("communityAuthoring");
        enabled = section == null || section.getBoolean("enabled", true);
        List<String> types = section == null ? List.of("events", "dialogues") : section.getStringList("types");
        for (String type : types.isEmpty() ? List.of("events", "dialogues") : types) {
            try {
                allowedTypes.add(HermesContentType.byId(type));
            } catch (Exception exception) {
                plugin.getLogger().warning("Unknown community authoring content type: " + type);
            }
        }
        List<String> forbidden = section == null ? List.of() : section.getStringList("forbiddenActions");
        if (forbidden.isEmpty()) {
            forbidden = List.of("command", "run_command", "permission", "modify_attribute", "set_block",
                    "set_instance_block", "paste_schematic", "reset_instance");
        }
        forbidden.forEach(action -> forbiddenActions.add(action.toLowerCase(Locale.ROOT)));
        maxCurrencyAmount = section == null ? 50 : section.getInt("maxCurrencyAmount", 50);
        maxItemAmount = section == null ? 16 : section.getInt("maxItemAmount", 16);
        maxPendingPerAuthor = section == null ? 5 : section.getInt("maxPendingPerAuthor", 5);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Map<String, Object> settings() {
        return Map.of("enabled", enabled,
                "types", allowedTypes.stream().map(HermesContentType::id).sorted().toList(),
                "forbiddenActions", forbiddenActions.stream().sorted().toList(),
                "maxCurrencyAmount", maxCurrencyAmount,
                "maxItemAmount", maxItemAmount);
    }

    public synchronized Map<String, Object> submit(HermesWebUser author, HermesContentType type, String path, String yaml) {
        if (!enabled) return failure("Community authoring is disabled.");
        if (!allowedTypes.contains(type)) return failure("Authors cannot submit " + type.id() + " content.");
        if (path == null || path.isBlank()) return failure("Missing content path.");
        long pending = load().stream().filter(entry -> entry.status() == Status.PENDING
                && entry.authorId().equals(author.playerId().toString())).count();
        if (pending >= maxPendingPerAuthor) {
            return failure("You already have " + pending + " submissions waiting for review.");
        }
        List<Map<String, Object>> errors = new ArrayList<>(policyErrors(yaml));
        Map<String, Object> validation = contentService.validate(type, path, yaml);
        if (!Boolean.TRUE.equals(validation.get("valid")) && validation.get("errors") instanceof List<?> list) {
            for (Object error : list) {
                if (error instanceof Map<?, ?> map) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    map.forEach((key, value) -> copy.put(String.valueOf(key), value));
                    errors.add(copy);
                }
            }
        }
        if (!errors.isEmpty()) return Map.of("success", false, "errors", errors);
        String id = UUID.randomUUID().toString().substring(0, 8);
        Submission submission = new Submission(id, type.id(), path, yaml, author.playerId().toString(),
                author.playerName() == null ? author.playerId().toString() : author.playerName(),
                System.currentTimeMillis(), Status.PENDING, "", "");
        save(submission);
        return Map.of("success", true, "submission", dto(submission, false));
    }

    public synchronized List<Map<String, Object>> list(HermesWebUser user) {
        boolean editor = user.role().canEdit();
        return load().stream()
                .filter(entry -> editor ? entry.status() == Status.PENDING : entry.authorId().equals(user.playerId().toString()))
                .sorted(Comparator.comparingLong(Submission::submittedAt).reversed())
                .map(entry -> dto(entry, true))
                .toList();
    }

    public CompletableFuture<Map<String, Object>> approve(HermesWebUser reviewer, String id) {
        Submission submission;
        synchronized (this) {
            submission = find(id);
            if (submission == null || submission.status() != Status.PENDING || !publishing.add(id)) {
                return CompletableFuture.completedFuture(failure("Submission is not pending."));
            }
        }
        CompletableFuture<Map<String, Object>> published;
        try {
            HermesContentType type = HermesContentType.byId(submission.type());
            String credited = withAuthor(submission.yaml(), submission.authorName());
            published = contentService.publish(type, submission.path(), credited);
        } catch (RuntimeException e) {
            published = CompletableFuture.failedFuture(e);
        }
        return published.thenApply(result -> {
            if (Boolean.TRUE.equals(result.get("success"))) {
                synchronized (this) {
                    save(submission.withStatus(Status.APPROVED, reviewerName(reviewer), ""));
                }
                plugin.getLogger().info("Community submission " + id + " by " + submission.authorName()
                        + " approved by " + reviewerName(reviewer) + ": " + submission.type() + "/" + submission.path());
            }
            return result;
        }).whenComplete((result, error) -> {
            synchronized (this) {
                publishing.remove(id);
            }
        });
    }

    public synchronized Map<String, Object> reject(HermesWebUser reviewer, String id, String note) {
        Submission submission = find(id);
        if (submission == null || submission.status() != Status.PENDING || publishing.contains(id)) return failure("Submission is not pending.");
        save(submission.withStatus(Status.REJECTED, reviewerName(reviewer), note == null ? "" : note));
        return Map.of("success", true);
    }

    /** Checks that authors cannot do through review what only the team may do. */
    List<Map<String, Object>> policyErrors(String yaml) {
        List<Map<String, Object>> errors = new ArrayList<>();
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml == null ? "" : yaml);
        } catch (InvalidConfigurationException exception) {
            return errors;
        }
        scan(config, "", errors);
        return errors;
    }

    private void scan(ConfigurationSection section, String path, List<Map<String, Object>> errors) {
        String type = section.getString("type");
        if (type != null) checkComponent(section, type.toLowerCase(Locale.ROOT), path, errors);
        for (String key : section.getKeys(false)) {
            String child = path.isEmpty() ? key : path + "." + key;
            Object value = section.get(key);
            if (value instanceof ConfigurationSection nested) {
                scan(nested, child, errors);
            } else if (value instanceof List<?> list) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) instanceof Map<?, ?> map) {
                        YamlConfiguration wrapper = new YamlConfiguration();
                        map.forEach((k, v) -> wrapper.set(String.valueOf(k), v));
                        scan(wrapper, child + "[" + i + "]", errors);
                    }
                }
            }
        }
    }

    private void checkComponent(ConfigurationSection section, String type, String path, List<Map<String, Object>> errors) {
        if (forbiddenActions.contains(type)) {
            errors.add(error("Action not allowed", "Community content cannot use '" + type + "'. Ask the team for help.", path));
        }
        if (type.equals("give_currency") && section.getDouble("amount", 0) > maxCurrencyAmount) {
            errors.add(error("Reward too large", "Currency rewards are capped at " + maxCurrencyAmount + ".", path));
        }
        if (type.equals("give_item") && section.getInt("amount", 1) > maxItemAmount) {
            errors.add(error("Reward too large", "Item rewards are capped at " + maxItemAmount + " per action.", path));
        }
    }

    private static String withAuthor(String yaml, String author) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            return yaml;
        }
        if (config.contains("author")) {
            return yaml.replaceFirst("(?m)^author:.*$", "author: \"" + author.replace("\"", "") + "\"");
        }
        return "author: \"" + author.replace("\"", "") + "\"\n" + yaml;
    }

    private Submission find(String id) {
        return load().stream().filter(entry -> entry.id().equals(id)).findFirst().orElse(null);
    }

    private List<Submission> load() {
        List<Submission> result = new ArrayList<>();
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) return result;
        for (File file : files) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
            try {
                result.add(new Submission(config.getString("id", file.getName().replace(".yml", "")),
                        config.getString("type", ""), config.getString("path", ""), config.getString("yaml", ""),
                        config.getString("authorId", ""), config.getString("authorName", ""),
                        config.getLong("submittedAt"), Status.valueOf(config.getString("status", "PENDING")),
                        config.getString("reviewer", ""), config.getString("note", "")));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Skipping broken review submission " + file.getName());
            }
        }
        return result;
    }

    private void save(Submission submission) {
        folder.mkdirs();
        YamlConfiguration config = new YamlConfiguration();
        config.set("id", submission.id());
        config.set("type", submission.type());
        config.set("path", submission.path());
        config.set("yaml", submission.yaml());
        config.set("authorId", submission.authorId());
        config.set("authorName", submission.authorName());
        config.set("submittedAt", submission.submittedAt());
        config.set("status", submission.status().name());
        config.set("reviewer", submission.reviewer());
        config.set("note", submission.note());
        try {
            config.save(new File(folder, submission.id() + ".yml"));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save review submission " + submission.id(), exception);
        }
    }

    private Map<String, Object> dto(Submission submission, boolean withYaml) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", submission.id());
        dto.put("type", submission.type());
        dto.put("path", submission.path());
        dto.put("authorName", submission.authorName());
        dto.put("submittedAt", submission.submittedAt());
        dto.put("status", submission.status().name());
        dto.put("reviewer", submission.reviewer());
        dto.put("note", submission.note());
        dto.put("overwrites", overwrites(submission));
        if (withYaml) dto.put("yaml", submission.yaml());
        return dto;
    }

    private boolean overwrites(Submission submission) {
        try {
            Map<String, Object> existing = contentService.read(HermesContentType.byId(submission.type()), submission.path());
            Object yaml = existing.get("yaml");
            return yaml instanceof String text && !text.isBlank();
        } catch (Exception exception) {
            return false;
        }
    }

    private static String reviewerName(HermesWebUser reviewer) {
        return reviewer.playerName() == null ? reviewer.playerId().toString() : reviewer.playerName();
    }

    private static Map<String, Object> failure(String message) {
        return Map.of("success", false, "errors", List.of(error("Submission failed", message, "")));
    }

    private static Map<String, Object> error(String title, String message, String location) {
        return Map.of("title", title, "message", message, "location", location);
    }

    private record Submission(String id, String type, String path, String yaml, String authorId, String authorName,
                              long submittedAt, Status status, String reviewer, String note) {
        Submission withStatus(Status next, String reviewedBy, String reviewNote) {
            return new Submission(id, type, path, yaml, authorId, authorName, submittedAt, next, reviewedBy, reviewNote);
        }
    }
}
