package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.erethon.bedrock.database.BedrockDBConnection;
import de.erethon.bedrock.database.EDatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Reads what Argus has recorded. It has connections and threads of its own, so a slow page never keeps players waiting. */
final class Insights {

    /** Runs of dungeons name their players, so only admins get these answers as they are. */
    static final String RUNS = "dungeonruns";
    static final String RUN = "dungeonrun";
    private static final int THREADS = 3;
    private static final long KEEP_MINUTES = 5;
    private static final int LONGEST_DAYS = 14;
    /** Who comes back after a month only shows over a longer time, and these lists are small. */
    private static final int LONGEST_PLAYER_DAYS = 90;
    private static final long CACHE_MILLIS = 60_000;
    private static final Set<String> CONTEXTS = Set.of("PVE", "PVP", "ARENA", "DUNGEON");
    private static final Map<String, Map<String, String>> DETAILS = Map.of("skill", InsightQueries.SKILL, "enemy", InsightQueries.ENEMY, "quest", InsightQueries.QUEST, "event", InsightQueries.EVENT);
    private static final Pattern VALUE = Pattern.compile("\\$(\\d)");
    private static final Pattern TABLE = Pattern.compile("insights\\.\\w+");
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();

    private static final String VERSIONS = """
            select id, time, server, author, cardinality(changed) as amount, changed[1:20] as changed,
              exists (select from unnest(changed) as path where not starts_with(path, 'QuestsXL/') and not starts_with(path, 'Hephaestus/shops/') and not starts_with(path, 'Factions/')) as combat
            from insights.versions order by id desc limit 50""";
    private static final String STATE = """
            select (select max(time) from insights.positions where time > now() - interval '14 days') as latest,
              (select coalesce(sum(rows), 0) from insights.gaps where time > now() - interval '14 days')::int as lost""";
    private static final String CHANGED = "select id, time, server, author, changed from insights.versions where id = $1";
    private static final String PERIODS = """
            select path,
              (select max(time) from insights.versions v where v.server = $2 and v.id < $1 and path = any(v.changed)) as since,
              (select min(time) from insights.versions v where v.server = $2 and v.id > $1 and path = any(v.changed)) as until
            from insights.versions change cross join lateral unnest(change.changed) as path where change.id = $1""";
    private static final String AROUND = """
            select count(*)::int as others, (select min(time) from insights.payments where server = $2 and time > $3::timestamptz) as paid
            from insights.versions where server = $2 and id <> $1 and time > $3::timestamptz and time < $4::timestamptz""";

    record Filter(int days, Integer version, String context, boolean marked, String name) {

        static Filter read(Map<String, String> query) {
            String context = query.getOrDefault("context", ""), name = query.getOrDefault("name", "");
            Integer days = number(query.get("days")), version = number(query.get("version"));
            return new Filter(days == null || days == 0 ? 7 : Math.clamp(days, 1, LONGEST_PLAYER_DAYS), version == null || version == 0 ? null : version,
                    CONTEXTS.contains(context) ? context : null, "1".equals(query.get("marked")), name.substring(0, Math.min(100, name.length())));
        }

        private static Integer number(String text) {
            try {
                return text == null ? null : Integer.valueOf(text.trim());
            } catch (NumberFormatException exception) {
                return null;
            }
        }
    }

    /** A changed file and what it is about. The name of the file is the id. */
    record Subject(String kind, String name) {

        private static final Map<String, String> KINDS = Map.of("Spellbook/spells/", "skills", "Aether/creatures/", "enemies", "Hecate/traitlines/", "disciplines",
                "QuestsXL/quests/", "quests", "QuestsXL/events/", "events");

        static Subject of(String path) {
            if (!path.endsWith(".yml")) return null;
            return KINDS.entrySet().stream().filter(kind -> path.startsWith(kind.getKey())).findFirst()
                    .map(kind -> new Subject(kind.getValue(), path.substring(path.lastIndexOf('/') + 1, path.length() - 4))).orElse(null);
        }
    }

    private record Question(String name, Filter filter) {
    }

    private record Answer(long time, CompletableFuture<String> json) {
    }

    private static final class Database extends EDatabaseManager {

        Database(BedrockDBConnection connection) {
            super(connection, Runnable::run);
        }

        Connection open() throws SQLException {
            return dataSource.getConnection();
        }

        @Override
        protected CompletableFuture<Void> initializeSchema() {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        protected void registerCustomMappers() {
        }
    }

    private final String url;
    private final String user;
    private final String password;
    private final ExecutorService threads = Executors.newFixedThreadPool(THREADS, Thread.ofPlatform().daemon().name("Hermes insights ", 0).factory());
    private final Map<Question, Answer> cache = new ConcurrentHashMap<>();
    private final ScheduledExecutorService keeper = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("Hermes dungeon runs").factory());
    private final Logger logger;
    private Database database;

    Insights(String url, String user, String password, Logger logger) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.logger = logger;
        if (url != null) keeper.scheduleWithFixedDelay(this::keepRuns, 1, KEEP_MINUTES, TimeUnit.MINUTES);
    }

    static boolean knows(String name) {
        return InsightQueries.LISTS.containsKey(name) || DETAILS.containsKey(name) || Set.of("versions", "state", "change", RUNS, RUN).contains(name);
    }

    /** @return the answer as JSON */
    CompletableFuture<String> read(String name, Filter filter) {
        long now = System.currentTimeMillis();
        cache.values().removeIf(answer -> now - answer.time() > CACHE_MILLIS || answer.json().isCompletedExceptionally());
        if (filter.days() > LONGEST_DAYS && !InsightQueries.PLAYERS.contains(name)) {
            filter = new Filter(LONGEST_DAYS, filter.version(), filter.context(), filter.marked(), filter.name());
        }
        // The name only matters for a single thing.
        Question question = new Question(name, DETAILS.containsKey(name) || name.equals(RUN) ? filter : new Filter(filter.days(), filter.version(), filter.context(), filter.marked(), ""));
        return cache.computeIfAbsent(question, key -> new Answer(now, CompletableFuture.supplyAsync(() -> load(name, key.filter()), threads))).json();
    }

    /** Runs have to be kept before Argus deletes their hits. */
    private void keepRuns() {
        try (Connection connection = database().open(); var statement = connection.createStatement()) {
            if (!hasRuns(connection, "insights.hits")) return;
            statement.execute(DungeonRuns.TABLE);
            DungeonRuns.keepAll(connection);
        } catch (Exception exception) {
            // It has to go on with the next try.
            logger.log(Level.WARNING, "Could not keep the recordings of dungeon runs", exception);
        }
    }

    /** Ariadne creates its table for runs, Argus the one for hits and Hermes the one for recordings. */
    private static boolean hasRuns(Connection connection, String other) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("select to_regclass('dungeon_moments') is not null and to_regclass(?) is not null")) {
            statement.setString(1, other);
            try (ResultSet found = statement.executeQuery()) {
                return found.next() && found.getBoolean(1);
            }
        }
    }

    /** Argus creates its tables when it starts, so an older one does not have all of them yet. */
    private static boolean isRecorded(Connection connection, String query) throws SQLException {
        String[] tables = TABLE.matcher(query).results().map(MatchResult::group).distinct().toArray(String[]::new);
        try (PreparedStatement statement = connection.prepareStatement("select coalesce(bool_and(to_regclass(name) is not null), true) from unnest(?) as name")) {
            statement.setArray(1, connection.createArrayOf("text", tables));
            try (ResultSet found = statement.executeQuery()) {
                return found.next() && found.getBoolean(1);
            }
        }
    }

    private static String recorded(Connection connection, String query, Object... values) throws SQLException {
        return isRecorded(connection, query) ? rows(connection, query, values) : "[]";
    }

    void close() {
        keeper.shutdownNow();
        threads.shutdownNow();
        synchronized (this) {
            if (database != null) database.close();
            database = null;
        }
    }

    private synchronized Database database() {
        if (url == null) throw new IllegalStateException("No database in environment.yml");
        if (database == null) database = new Database(new BedrockDBConnection(url, user, password, "org.postgresql.ds.PGSimpleDataSource", THREADS, 0));
        return database;
    }

    private String load(String name, Filter filter) {
        try (Connection connection = database().open()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement()) {
                    statement.execute("set transaction read only");
                    statement.execute("set local statement_timeout = '20s'");
                }
                return load(connection, name, filter);
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String load(Connection connection, String name, Filter filter) throws SQLException {
        Object[] values = {filter.days(), filter.version(), filter.context(), filter.marked(), filter.name()};
        return switch (name) {
            case "versions" -> rows(connection, VERSIONS);
            case "state" -> rows(connection, STATE);
            case "change" -> GSON.toJson(change(connection, filter));
            case RUNS -> hasRuns(connection, "insights.dungeon_recordings") ? rows(connection, DungeonRuns.LIST) : "[]";
            case RUN -> hasRuns(connection, "insights.dungeon_recordings") ? GSON.toJson(DungeonRuns.read(connection, filter.name())) : "null";
            default -> {
                Map<String, String> parts = DETAILS.get(name);
                if (parts == null) yield recorded(connection, InsightQueries.LISTS.get(name), values);
                JsonObject all = new JsonObject();
                for (Map.Entry<String, String> part : parts.entrySet()) all.add(part.getKey(), JsonParser.parseString(recorded(connection, part.getValue(), values)));
                yield all.toString();
            }
        };
    }

    /** Everything before and after a version. What was changed itself is only compared until it was changed again. */
    private static JsonObject change(Connection connection, Filter filter) throws SQLException {
        if (filter.version() == null) return null;
        JsonArray versions = parse(rows(connection, CHANGED, filter.version()));
        if (versions.isEmpty()) return null;
        JsonObject version = versions.get(0).getAsJsonObject();
        Instant time = instant(version.get("time"));
        String server = version.get("server").getAsString();
        Duration span = Duration.ofDays(filter.days());
        Instant first = time.minus(span), last = time.plus(span);

        JsonArray changed = new JsonArray();
        Map<String, JsonArray> own = new HashMap<>();
        for (JsonElement element : parse(rows(connection, PERIODS, filter.version(), server))) {
            JsonObject period = element.getAsJsonObject();
            Subject subject = Subject.of(period.get("path").getAsString());
            if (subject == null) continue;
            JsonObject item = new JsonObject();
            item.addProperty("kind", subject.kind());
            item.addProperty("name", subject.name());
            changed.add(item);
            Instant since = instant(period.get("since")), until = instant(period.get("until"));
            JsonObject limits = new JsonObject();
            limits.addProperty("name", subject.name());
            limits.addProperty("since", (since != null && since.isAfter(first) ? since : first).toString());
            limits.addProperty("until", (until != null && until.isBefore(last) ? until : last).toString());
            own.computeIfAbsent(subject.kind(), kind -> new JsonArray()).add(limits);
        }

        JsonObject around = parse(rows(connection, AROUND, filter.version(), server, first.toString(), last.toString())).get(0).getAsJsonObject();
        Instant paid = instant(around.get("paid"));
        JsonObject result = new JsonObject();
        result.add("id", version.get("id"));
        result.add("time", version.get("time"));
        result.add("author", version.get("author"));
        result.add("others", around.get("others"));
        // Money is compared per day, and recording may have started in between.
        result.addProperty("before", paid == null ? filter.days() : Math.max(1 / 24d, days(paid, time)));
        result.addProperty("after", Math.clamp(days(time, Instant.now()), 1 / 24d, filter.days()));
        result.add("changed", changed);
        for (Map.Entry<String, String> part : InsightQueries.CHANGE.entrySet()) {
            result.add(part.getKey(), parse(rows(connection, part.getValue(), time.toString(), filter.days(), filter.context(), filter.marked(), server,
                    own.getOrDefault(part.getKey(), new JsonArray()).toString())));
        }
        return result;
    }

    private static double days(Instant from, Instant to) {
        return Duration.between(from, to).toMillis() / 86_400_000d;
    }

    private static Instant instant(JsonElement time) {
        return time == null || time.isJsonNull() ? null : OffsetDateTime.parse(time.getAsString()).toInstant();
    }

    private static JsonArray parse(String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    /** @return all rows as a JSON array */
    private static String rows(Connection connection, String query, Object... values) throws SQLException {
        List<Integer> order = new ArrayList<>();
        Matcher matcher = VALUE.matcher(query);
        String prepared = matcher.replaceAll(match -> {
            order.add(Integer.parseInt(match.group(1)) - 1);
            return "?";
        });
        try (PreparedStatement statement = connection.prepareStatement("select coalesce(json_agg(answer), '[]')::text from (" + prepared + ") answer")) {
            for (int i = 0; i < order.size(); i++) {
                Object value = values[order.get(i)];
                // Only a version or a place can be missing.
                if (value == null) statement.setNull(i + 1, order.get(i) == 1 ? Types.INTEGER : Types.VARCHAR);
                else statement.setObject(i + 1, value);
            }
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getString(1);
            }
        }
    }

    /** @return the answer about dungeon runs without the names of players */
    static String withoutNames(String json) {
        JsonElement answer = JsonParser.parseString(json);
        if (answer.isJsonArray()) {
            for (JsonElement run : answer.getAsJsonArray()) {
                if (run.getAsJsonObject().get("players") instanceof JsonArray players) players.forEach(player -> player.getAsJsonObject().remove("name"));
            }
        } else if (answer.isJsonObject()) answer.getAsJsonObject().remove("group");
        return GSON.toJson(answer);
    }

    /** @return whether the tables of Argus are missing */
    static boolean isMissing(Throwable problem) {
        for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && ("42P01".equals(sql.getSQLState()) || "3F000".equals(sql.getSQLState()))) return true;
        }
        return false;
    }
}
