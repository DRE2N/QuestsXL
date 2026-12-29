package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything about single runs of dungeons. Argus deletes hits after two weeks, so each run is put together once and kept as a recording.
 * Recordings know players only by their place in the group. Their names are added when somebody reads one.
 */
final class DungeonRuns {

    /** Goes up when recordings get new content. Older ones are made again as long as the hits are still there. */
    static final int FORMAT = 1;

    /** Milliseconds after the first heal of a cast. */
    private static final int AT_ONCE = 500;

    static final String TABLE = """
            create table if not exists insights.dungeon_recordings (run_id uuid primary key, format int not null, digest jsonb not null, recording text not null)""";

    /** Argus writes with a delay, and effects are only written when they end. */
    private static final String MISSING = """
            select r.run_id from dungeon_runs r left join insights.dungeon_recordings k using (run_id)
            where r.started_at is not null and r.ended_at::timestamptz between now() - interval '13 days' and now() - interval '1 minute' and (k.format is null or k.format < ?)
            order by r.ended_at desc limit 50""";

    static final String LIST = """
            select r.run_id::text as id, r.dungeon, r.version, r.week, r.level, r.points, r.oaths, r.group_size as size, r.seconds, r.fought, r.falls, r.chambers as cleared, r.length, r.kills, r.won,
            r.started_at as started, r.ended_at::timestamptz as ended, k.digest,
            (select jsonb_agg(jsonb_build_object('name', p.name, 'powers', p.powers) order by p.name, p.player_id) from dungeon_run_players p where p.run_id = r.run_id) as players,
            (select jsonb_agg(entry order by entry->'chamber') from (select jsonb_build_object('chamber', m.chamber,
            'kind', min(m.details->>'kind') filter (where m.kind = 'chamber' and m.details->>'kind' <> 'secret'), 'built', min(m.details->>'built') filter (where m.kind = 'chamber'),
            'trial', min(m.details->>'trial') filter (where m.kind = 'chamber'), 'twist', min(m.details->>'twist') filter (where m.kind = 'chamber'),
            'expected', min((m.details->>'expected')::float) filter (where m.kind = 'chamber'), 'seconds', max((m.details->>'seconds')::float) filter (where m.kind = 'clear'),
            'falls', count(*) filter (where m.kind = 'fall'), 'wipes', count(*) filter (where m.kind = 'wipe')) as entry
            from dungeon_moments m where m.run_id = r.run_id group by m.chamber) each) as chambers,
            (select jsonb_agg(jsonb_build_object('power', choice.power, 'taken', choice.taken, 'declined', choice.declined)) from (select power, count(*) filter (where taken) as taken, count(*) filter (where not taken) as declined
            from (select m.details->>'power' as power, true as taken from dungeon_moments m where m.run_id = r.run_id and m.kind = 'power'
            union all select jsonb_array_elements_text(m.details->'declined'), false from dungeon_moments m where m.run_id = r.run_id and m.kind = 'power' and jsonb_typeof(m.details->'declined') = 'array') offer group by power) choice) as choices
            from dungeon_runs r left join insights.dungeon_recordings k using (run_id) where r.started_at is not null order by r.ended_at desc limit 500""";

    private static final String RUN = """
            select run_id::text as id, dungeon, version, seed::text as seed, week, season, level, points, oaths, group_size as size, seconds, rated, fought, falls, chambers as cleared, length, kills, won,
            to_char(started_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"') as started, (extract(epoch from ended_at::timestamptz - started_at) * 1000)::int as length_ms
            from dungeon_runs where run_id = ?::uuid and started_at is not null""";

    /** In the order in which everything else counts them. */
    static final String NAMES = "select name from dungeon_run_players where run_id = ?::uuid order by name, player_id";

    private static final String SCOPE = """
            with run as (select started_at as since, ended_at::timestamptz + interval '3 seconds' as until from dungeon_runs where run_id = ?::uuid),
            seats as (select character_id as character, player_id, (row_number() over (order by name, player_id) - 1)::int as seat from dungeon_run_players where run_id = ?::uuid)
            """;

    /** Seats are numbers, everything else that acts is a name. */
    private static final Map<String, String> SECTIONS = sections();

    private static final Gson GSON = new GsonBuilder().serializeNulls().create();

    record Recording(JsonObject content, JsonObject digest) {
    }

    private DungeonRuns() {
    }

    private static Map<String, String> sections() {
        String at = "(extract(epoch from %s.time - since) * 1000)::int as at";
        String during = "%s.time between (select since from run) and (select until from run) and %s.context = 'DUNGEON'";
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("players", """
                select s.seat, p.powers, p.stats, b.class, b.discipline, b.level, b.traits, b.skills, b.items from seats s join dungeon_run_players p on p.player_id = s.player_id and p.run_id = ?::uuid
                left join lateral (select f.build from insights.fights f, run where f.character = s.character and f.build is not null and AT_F group by f.build order by sum(f.seconds) desc limit 1) used on true
                left join insights.builds b on b.id = used.build order by s.seat""");
        sections.put("moments", """
                select AT, m.chamber, m.kind, s.seat as player, by.seat as by, m.details - 'by' - 'name' as details from dungeon_moments m cross join run left join seats s using (player_id)
                left join seats by on by.player_id::text = m.details->>'by' where m.run_id = ?::uuid order by m.place""");
        sections.put("hits", """
                select AT, a.seat as attacker, case when a.seat is null then h.attacker end as enemy, t.seat as target, case when t.seat is null then h.target end as victim, coalesce(h.spell, h.source) as source,
                case when h.cast_id is not null then dense_rank() over (order by h.cast_id) end as cast, h.result, h.applied, h.requested, h.target_health as health, h.critical, h.cause, h.element, h.distance, h.x, h.z
                from insights.hits h cross join run left join seats a on a.character = h.attacker_character left join seats t on t.character = h.target_character
                where DURING and coalesce(a.seat, t.seat) is not null and h.target <> 'minecraft:mannequin' and (h.result in ('HIT', 'KILL') or a.seat is null or t.seat is null) order by h.time""");
        sections.put("heals", """
                select AT, a.seat as healer, t.seat as target, case when t.seat is null then h.target end as other, coalesce(h.spell, h.source) as source, case when h.cast_id is not null then dense_rank() over (order by h.cast_id) end as cast, h.amount, h.applied
                from insights.heals h cross join run left join seats a on a.character = h.healer_character left join seats t on t.character = h.target_character
                where DURING and coalesce(a.seat, t.seat) is not null order by h.time""");
        sections.put("casts", """
                select AT, s.seat as player, c.spell, c.outcome, c.x, c.z from insights.casts c cross join run join seats s on s.character = c.character where DURING order by c.time""");
        sections.put("effects", """
                select AT, (e.seconds * 1000)::int as lasted, e.effect, e.positive, e.stacks, e.ended, e.spell, a.seat as caster, case when a.seat is null then e.caster end as enemy, t.seat as target, case when t.seat is null then e.target end as victim
                from insights.effects e cross join run left join seats a on a.character = e.caster_character left join seats t on t.character = e.target_character
                where DURING and coalesce(a.seat, t.seat) is not null order by e.time""");
        sections.put("deaths", """
                select AT, s.seat as player, d.killer, coalesce(d.spell, d.source) as source, d.cause, d.x, d.z from insights.deaths d cross join run join seats s on s.character = d.character where DURING order by d.time""");
        sections.put("stays", """
                select AT, (p.seconds * 1000)::int as lasted, s.seat as player, p.x, p.y, p.z from insights.positions p cross join run join seats s on s.character = p.character where DURING order by p.time""");
        sections.put("fights", """
                select AT, s.seat as player, (f.attributes->>'max_health')::real as health, f.ping, f.tick_millis as tick from insights.fights f cross join run join seats s on s.character = f.character where DURING order by f.time""");
        Map<String, String> tables = Map.of("moments", "m", "hits", "h", "heals", "h", "casts", "c", "effects", "e", "deaths", "d", "stays", "p", "fights", "f");
        sections.replaceAll((name, query) -> {
            String table = tables.getOrDefault(name, "f");
            return SCOPE + query.replace("AT_F", during.formatted("f", "f")).replace("AT,", at.formatted(table) + ",").replace("DURING", during.formatted(table, table));
        });
        return sections;
    }

    // -- Recordings

    /** Makes recordings of all runs that have none yet. */
    static void keepAll(Connection connection) throws SQLException {
        List<String> missing = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(MISSING)) {
            statement.setInt(1, FORMAT);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) missing.add(result.getString(1));
            }
        }
        for (String run : missing) {
            Recording recording = record(connection, run);
            if (recording == null) continue;
            try (PreparedStatement statement = connection.prepareStatement("insert into insights.dungeon_recordings (run_id, format, digest, recording) values (?::uuid, ?, ?::jsonb, ?) "
                    + "on conflict (run_id) do update set format = excluded.format, digest = excluded.digest, recording = excluded.recording")) {
                statement.setString(1, run);
                statement.setInt(2, FORMAT);
                statement.setString(3, GSON.toJson(recording.digest()));
                statement.setString(4, GSON.toJson(recording.content()));
                statement.executeUpdate();
            }
        }
    }

    /** @return the recording with the names of its players, or null if there is no such run */
    static JsonObject read(Connection connection, String run) throws SQLException {
        if (!isId(run)) return null;
        JsonObject content = null;
        try (PreparedStatement statement = connection.prepareStatement("select recording from insights.dungeon_recordings where run_id = ?::uuid")) {
            statement.setString(1, run);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) content = JsonParser.parseString(result.getString(1)).getAsJsonObject();
            }
        }
        if (content == null) {
            Recording recording = record(connection, run);
            if (recording == null) return null;
            content = recording.content();
        }
        JsonArray group = new JsonArray();
        try (PreparedStatement statement = connection.prepareStatement(NAMES)) {
            statement.setString(1, run);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) group.add(result.getString(1));
            }
        }
        content.add("group", group);
        return content;
    }

    private static boolean isId(String run) {
        try {
            return UUID.fromString(run).toString().equals(run);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static Recording record(Connection connection, String run) throws SQLException {
        Names names = new Names();
        JsonObject content = new JsonObject();
        try (PreparedStatement statement = connection.prepareStatement(RUN)) {
            statement.setString(1, run);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                JsonObject about = new JsonObject();
                ResultSetMetaData columns = result.getMetaData();
                for (int i = 1; i <= columns.getColumnCount(); i++) about.add(columns.getColumnLabel(i), value(result.getObject(i), null));
                content.add("run", about);
            }
        }
        Map<String, JsonObject> sections = new LinkedHashMap<>();
        for (Map.Entry<String, String> section : SECTIONS.entrySet()) {
            try (PreparedStatement statement = connection.prepareStatement(section.getValue())) {
                for (int i = 1; i <= statement.getParameterMetaData().getParameterCount(); i++) statement.setString(i, run);
                try (ResultSet result = statement.executeQuery()) {
                    sections.put(section.getKey(), section(result, names));
                }
            }
        }
        sections.forEach(content::add);
        content.add("names", names.all);
        return new Recording(content, digest(sections, names));
    }

    /** Texts repeat thousands of times, so rows only have their number. */
    private static final class Names {
        private final Map<String, Integer> numbers = new LinkedHashMap<>();
        private final JsonArray all = new JsonArray();

        private int number(String text) {
            return numbers.computeIfAbsent(text, key -> {
                all.add(key);
                return all.size() - 1;
            });
        }

        private String text(JsonElement number) {
            return number.isJsonNull() ? null : all.get(number.getAsInt()).getAsString();
        }
    }

    private static JsonObject section(ResultSet result, Names names) throws SQLException {
        ResultSetMetaData about = result.getMetaData();
        JsonArray columns = new JsonArray(), texts = new JsonArray(), rows = new JsonArray();
        for (int i = 1; i <= about.getColumnCount(); i++) {
            columns.add(about.getColumnLabel(i));
            if (about.getColumnTypeName(i).equals("text")) texts.add(i - 1);
        }
        while (result.next()) {
            JsonArray row = new JsonArray();
            for (int i = 1; i <= columns.size(); i++) row.add(value(result.getObject(i), names));
            rows.add(row);
        }
        JsonObject section = new JsonObject();
        section.add("columns", columns);
        section.add("texts", texts);
        section.add("rows", rows);
        return section;
    }

    private static JsonElement value(Object value, Names names) {
        return switch (value) {
            case null -> JsonNull.INSTANCE;
            case String text -> names == null ? new JsonPrimitive(text) : new JsonPrimitive(names.number(text));
            case Boolean flag -> new JsonPrimitive(flag);
            case Float number -> rounded(number);
            case Double number -> rounded(number);
            case Number number -> new JsonPrimitive(number);
            default -> JsonParser.parseString(value.toString());
        };
    }

    private static JsonPrimitive rounded(double value) {
        double rounded = Math.round(value * 10) / 10.0;
        return rounded == Math.rint(rounded) ? new JsonPrimitive((long) rounded) : new JsonPrimitive(rounded);
    }

    // -- Digest

    /** One row with its values by name. */
    private record Row(JsonArray values, Map<String, Integer> columns, Names names) {
        private JsonElement get(String column) {
            return values.get(columns.get(column));
        }

        private boolean has(String column) {
            return !get(column).isJsonNull();
        }

        private double number(String column) {
            return has(column) ? get(column).getAsDouble() : 0;
        }

        private int seat(String column) {
            return has(column) ? get(column).getAsInt() : -1;
        }

        private String text(String column) {
            return names.text(get(column));
        }
    }

    private static List<Row> rows(JsonObject section, Names names) {
        Map<String, Integer> columns = new HashMap<>();
        for (JsonElement column : section.getAsJsonArray("columns")) columns.put(column.getAsString(), columns.size());
        return section.getAsJsonArray("rows").asList().stream().map(row -> new Row(row.getAsJsonArray(), columns, names)).toList();
    }

    /** Later hits only know the class of a skill, which has the same name as the skill. */
    static String skill(String source) {
        return source == null ? "unknown" : source.startsWith("class:") ? source.substring(Math.max(source.lastIndexOf('.'), source.lastIndexOf('$')) + 1) : source;
    }

    private static void add(JsonObject totals, String name, double value) {
        totals.add(name, rounded((totals.has(name) ? totals.get(name).getAsDouble() : 0) + value));
    }

    private static JsonObject inside(JsonObject parent, String name) {
        if (!parent.has(name)) parent.add(name, new JsonObject());
        return parent.getAsJsonObject(name);
    }

    /** The totals that are compared between runs. */
    private static JsonObject digest(Map<String, JsonObject> sections, Names names) {
        List<JsonObject> players = new ArrayList<>();
        for (Row row : rows(sections.get("players"), names)) {
            JsonObject player = new JsonObject();
            player.addProperty("discipline", row.text("discipline"));
            player.add("level", row.get("level"));
            player.add("traits", row.get("traits"));
            for (String total : List.of("damage", "taken", "healing", "overheal")) player.addProperty(total, 0);
            player.add("skills", new JsonObject());
            players.add(player);
        }
        JsonObject attacks = new JsonObject();
        for (Row row : rows(sections.get("hits"), names)) {
            int attacker = row.seat("attacker"), target = row.seat("target");
            boolean landed = List.of("HIT", "KILL").contains(row.text("result"));
            if (target >= 0 && attacker < 0) {
                // Falling and the like have no attacker, but a cause.
                String enemy = row.has("enemy") ? row.text("enemy") : "", source = row.has("enemy") ? skill(row.text("source")) : String.valueOf(row.text("cause"));
                JsonObject attack = inside(attacks, enemy + "|" + source);
                if (landed) {
                    add(players.get(target), "taken", row.number("applied"));
                    add(attack, "damage", row.number("applied"));
                    add(attack, "hits", 1);
                    if (row.text("result").equals("KILL")) add(attack, "falls", 1);
                    attack.add("most", rounded(Math.max(attack.has("most") ? attack.get("most").getAsDouble() : 0, row.number("applied"))));
                } else if (row.text("result").equals("DODGED")) add(attack, "dodged", 1);
            } else if (landed && attacker >= 0 && target < 0) {
                add(players.get(attacker), "damage", row.number("applied"));
                JsonObject skill = inside(players.get(attacker).getAsJsonObject("skills"), skill(row.text("source")));
                add(skill, "damage", row.number("applied"));
                add(skill, "hits", 1);
            }
        }
        // What a cast heals at once and what comes later is a big difference for a group in danger.
        Map<String, Double> casts = new HashMap<>();
        for (Row row : rows(sections.get("heals"), names)) {
            if (row.seat("healer") < 0) continue;
            JsonObject healer = players.get(row.seat("healer")), skill = inside(healer.getAsJsonObject("skills"), skill(row.text("source")));
            double wasted = Math.max(0, row.number("amount") - row.number("applied"));
            add(healer, "healing", row.number("applied"));
            add(healer, "overheal", wasted);
            add(skill, "healing", row.number("applied"));
            add(skill, "overheal", wasted);
            if (!row.has("cast")) continue;
            String cast = row.seat("healer") + "|" + row.text("source") + "|" + row.get("cast");
            if (casts.putIfAbsent(cast, row.number("at")) == null) add(skill, "healed", 1);
            if (row.number("at") - casts.get(cast) <= AT_ONCE) add(skill, "atOnce", row.number("amount"));
        }
        for (Row row : rows(sections.get("casts"), names)) {
            if ("CAST".equals(row.text("outcome"))) add(inside(players.get(row.seat("player")).getAsJsonObject("skills"), skill(row.text("spell"))), "casts", 1);
        }
        JsonObject digest = new JsonObject();
        JsonArray group = new JsonArray();
        players.forEach(group::add);
        digest.add("players", group);
        digest.add("attacks", attacks);
        return digest;
    }
}
