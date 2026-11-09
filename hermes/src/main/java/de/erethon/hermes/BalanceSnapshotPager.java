package de.erethon.hermes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class BalanceSnapshotPager {

    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 250;

    private final HermesContentService contentService;
    private final BalanceSchemaService schemaService;
    private final HermesBalanceService balanceService;

    BalanceSnapshotPager(HermesContentService contentService, BalanceSchemaService schemaService,
                         HermesBalanceService balanceService) {
        this.contentService = contentService;
        this.schemaService = schemaService;
        this.balanceService = balanceService;
    }

    Map<String, Object> page(String profileId, Map<String, String> query) {
        PageRequest request = PageRequest.from(query);
        Cursor start = Cursor.parse(query.get("cursor"));
        Map<String, Object> profile = balanceService.profile(profileId);
        List<Map<String, Object>> pageRows = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        List<Map<String, Object>> schemas = schemaService.contentSchemas().stream()
                .filter(request::matchesSchema)
                .toList();
        Cursor next = null;

        search:
        for (int schemaIndex = start.schema(); schemaIndex < schemas.size(); schemaIndex++) {
            Map<String, Object> schema = schemas.get(schemaIndex);
            String typeId = String.valueOf(schema.getOrDefault("id", ""));
            HermesContentType type;
            try {
                type = HermesContentType.byId(typeId);
            } catch (IllegalArgumentException exception) {
                warnings.add(warning(typeId, "Unknown Hermes content type in balance schema."));
                continue;
            }
            try {
                List<Map<String, Object>> items = contentService.listItems(type);
                int firstItem = schemaIndex == start.schema() ? start.item() : 0;
                for (int itemIndex = firstItem; itemIndex < items.size(); itemIndex++) {
                    String path = String.valueOf(items.get(itemIndex).getOrDefault("path", ""));
                    if (!request.matchesItem(schema, path)) {
                        continue;
                    }
                    Map<String, Object> content = contentService.read(type, path);
                    String yaml = String.valueOf(content.getOrDefault("yaml", ""));
                    if (yaml.isBlank()) {
                        continue;
                    }
                    List<Map<String, Object>> matches = balanceService
                            .extractFile(schema, typeId, path, yaml, warnings).stream()
                            .filter(request::matchesRow)
                            .toList();
                    int firstRow = schemaIndex == start.schema() && itemIndex == start.item() ? start.row() : 0;
                    for (int rowIndex = firstRow; rowIndex < matches.size(); rowIndex++) {
                        if (pageRows.size() == request.limit()) {
                            next = new Cursor(schemaIndex, itemIndex, rowIndex);
                            break search;
                        }
                        pageRows.add(matches.get(rowIndex));
                    }
                }
            } catch (Exception exception) {
                warnings.add(warning(typeId, "Could not build balance page: " + message(exception)));
            }
        }

        balanceService.applyPageMetrics(pageRows, profile);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("profile", profile);
        result.put("rows", pageRows);
        result.put("warnings", warnings);
        result.put("generatedAt", System.currentTimeMillis());
        result.put("limit", request.limit());
        result.put("hasMore", next != null);
        result.put("nextCursor", next == null ? "" : next.encode());
        return result;
    }

    static boolean matchesForTest(Map<String, Object> schema, Map<String, Object> row,
                                  Map<String, String> query) {
        PageRequest request = PageRequest.from(query);
        return request.matchesSchema(schema)
                && request.matchesItem(schema, String.valueOf(row.getOrDefault("path", "")))
                && request.matchesRow(row);
    }

    private record PageRequest(String plugin, String kind, String side, String level, String modeled,
                               String search, int limit) {

        static PageRequest from(Map<String, String> query) {
            return new PageRequest(normalize(query.get("plugin")), normalize(query.get("kind")),
                    normalize(query.get("side")), normalize(query.get("level")),
                    normalize(query.get("modeled")), normalize(query.get("search")),
                    boundedInt(query.get("limit"), DEFAULT_LIMIT, 1, MAX_LIMIT));
        }

        boolean matchesSchema(Map<String, Object> schema) {
            return (plugin.isBlank() || normalize(schema.get("plugin")).equals(plugin))
                    && (kind.isBlank() || normalize(schema.get("kind")).equals(kind));
        }

        boolean matchesItem(Map<String, Object> schema, String path) {
            if (search.isBlank()) {
                return true;
            }
            String metadata = String.join(" ", String.valueOf(schema.getOrDefault("plugin", "")),
                    String.valueOf(schema.getOrDefault("id", "")),
                    String.valueOf(schema.getOrDefault("kind", "")), path);
            return normalize(metadata).contains(search);
        }

        boolean matchesRow(Map<String, Object> row) {
            if (!side.isBlank() && !normalize(row.get("side")).equals(side)) {
                return false;
            }
            if (!level.isBlank() && !normalize(row.get("level")).equals(level)) {
                return false;
            }
            if (!modeled.isBlank()) {
                boolean isModeled = Boolean.TRUE.equals(row.get("modeled"));
                if (("modeled".equals(modeled)) != isModeled) {
                    return false;
                }
            }
            if (search.isBlank()) {
                return true;
            }
            String haystack = String.join(" ",
                    value(row, "plugin"), value(row, "type"), value(row, "kind"), value(row, "path"),
                    value(row, "group"), value(row, "field"), value(row, "label"),
                    value(row, "category"), value(row, "attribute"), value(row, "metric"));
            return normalize(haystack).contains(search);
        }

        private static String value(Map<String, Object> row, String key) {
            return String.valueOf(row.getOrDefault(key, ""));
        }
    }

    private record Cursor(int schema, int item, int row) {

        static Cursor parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return new Cursor(0, 0, 0);
            }
            String[] parts = raw.split(":", -1);
            if (parts.length != 3) {
                return new Cursor(0, 0, 0);
            }
            return new Cursor(boundedInt(parts[0], 0, 0, Integer.MAX_VALUE),
                    boundedInt(parts[1], 0, 0, Integer.MAX_VALUE),
                    boundedInt(parts[2], 0, 0, Integer.MAX_VALUE));
        }

        String encode() {
            return schema + ":" + item + ":" + row;
        }
    }

    private static int boundedInt(String raw, int fallback, int minimum, int maximum) {
        try {
            return Math.max(minimum, Math.min(maximum, Integer.parseInt(raw)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String normalize(Object value) {
        return value == null ? "" : String.valueOf(value).trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Object> warning(String source, String message) {
        return Map.of("source", source, "message", message);
    }

    private static String message(Throwable throwable) {
        return throwable.getMessage() == null ? throwable.toString() : throwable.getMessage();
    }
}
