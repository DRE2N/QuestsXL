package de.erethon.questsxl.content;

import java.util.ArrayList;
import java.util.List;

/**
 * What became of new content.
 *
 * @param applied         false if it has errors. Then everything goes on with the old content
 * @param added           files that are new
 * @param changed         files that are different, or use something that is
 * @param removed         files that are gone
 * @param waiting         ids of events that are running and change when they end
 * @param needsFullReload what only changes with a full reload or restart, also from earlier publications
 */
public record PublishResult(boolean applied, List<String> added, List<String> changed, List<String> removed,
                            List<String> waiting, List<String> needsFullReload) {

    public PublishResult {
        added = List.copyOf(added);
        changed = List.copyOf(changed);
        removed = List.copyOf(removed);
        waiting = List.copyOf(waiting);
        needsFullReload = List.copyOf(needsFullReload);
    }

    public static PublishResult empty(boolean applied) {
        return new PublishResult(applied, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    public String summary() {
        if (!applied) return "Not applied, the content has errors";
        List<String> parts = new ArrayList<>();
        parts.add(added.size() + " added, " + changed.size() + " changed, " + removed.size() + " removed");
        if (!waiting.isEmpty()) parts.add("after the running event: " + String.join(", ", waiting));
        if (!needsFullReload.isEmpty()) parts.add("only with a full reload: " + String.join(", ", needsFullReload));
        return String.join("; ", parts);
    }
}
