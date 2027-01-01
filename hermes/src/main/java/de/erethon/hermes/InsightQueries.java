package de.erethon.hermes;

import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Insights pages ask the database of Argus. The values are $1 days, $2 version, $3 place, $4 whether the team
 * counts and $5 the name of a single thing. For {@link #CHANGE} they are $1 the time of the change, $2 the days on each side,
 * $3 place, $4 team, $5 the server and $6 the periods of what has changed itself.
 */
final class InsightQueries {

    private static final Pattern PART = Pattern.compile("\\{(\\w+)(?::(\\w+))?(?::([^}]*))?}");

    private static final Map<String, String> PARTS = Map.of(
            "dealtBySkill", """
                from insights.hits h where {where:h} and {skill:h} and h.attacker = 'player' and h.target_character is distinct from h.attacker_character""",
            "counts", """
                h.result in ('HIT', 'KILL')""",
            "runs", """
                runs as (select quest, character, started, stages from insights.quests where {where} and step = 'STARTED'),
                steps as (select s.quest, s.character, s.started, s.time, s.step, s.stage, lead(s.time) over run as until, lead(s.step) over run as next
                from insights.quests s join runs using (quest, character, started) window run as (partition by s.quest, s.character, s.started order by s.time, s.stage, s.step in ('COMPLETED', 'DROPPED')))""",
            "paid", """
                insights.payments where {where} and currency = 'herone'""",
            "created", """
                coalesce(sum(amount) filter (where amount > 0 and not transfer), 0)::float as created, coalesce(-sum(amount) filter (where amount < 0 and not transfer), 0)::float as removed""",
            "own", """
                own as (select * from jsonb_to_recordset($6::text::jsonb) as own(name text, since timestamptz, until timestamptz))""",
            // Accounts are counted by days in UTC, so their period begins with a day.
            "since", """
                ((now() at time zone 'UTC')::date - $1)""",
            // The days that Argus has summed up, and the ones after them from the sessions themselves, counted the same way.
            "daily", """
                newest as (select max(day) as summed from insights.returns),
                daily as (select r.day, r.first_day, coalesce(r.source, '') as source, coalesce(r.language, '') as language, coalesce(r.platform, '') as platform, r.accounts, r.seconds
                from insights.returns r where r.day >= {since} and r.first_day >= {since} and ($4 or r.tagged is not true)
                union all select o.day, o.first_day, o.source, o.language, o.platform, count(*)::int, sum(o.seconds)::real from (
                select (s.time at time zone 'UTC')::date as day, min(s.first_day) as first_day, coalesce(min(s.source), '') as source, coalesce(min(s.language), '') as language,
                coalesce(min(s.platform), '') as platform, bool_or(s.tag is not null) as tagged, sum(s.seconds) as seconds
                from insights.sessions s where s.time >= (greatest({since}, (select summed + 1 from newest))::timestamp at time zone 'UTC') group by 1, s.server, s.account) o
                where o.first_day >= {since} and ($4 or not o.tagged) group by 1, 2, 3, 4, 5)""",
            // Each new account with what it did on its first day and afterwards.
            "firsts", """
                mine as (select s.*, (s.time at time zone 'UTC')::date = s.first_day as early, coalesce(s.pack, '') as status from insights.sessions s
                where s.first_day >= {since} and s.time >= ({since}::timestamp at time zone 'UTC') and ($4 or s.tag is null)),
                firsts as (select account, coalesce(min(source), '') as source, coalesce(min(language) filter (where early), '') as language, coalesce(min(platform) filter (where early), '') as platform,
                bool_or(early and status <> '') as asked, bool_or(early and status = 'SUCCESSFULLY_LOADED') as loaded, coalesce(sum(seconds) filter (where early), 0) >= 600 as stayed,
                coalesce(max(level) filter (where early), 0) >= 2 as level2, coalesce(max(level), 0) >= 5 as level5, bool_or(not early) as back,
                (array_agg(pack_seconds order by time) filter (where early and status = 'SUCCESSFULLY_LOADED' and pack_seconds is not null))[1] as pack_seconds
                from mine group by 1 having bool_or(early))""");

    /** These look farther back than everything else. */
    static final Set<String> PLAYERS = Set.of("players", "playersources", "playerkinds", "playersteps");

    static final Map<String, String> LISTS = Map.ofEntries(
            Map.entry("summary", sql("""
                select
                (select count(*) from insights.fights where {where})::int as fights,
                (select count(distinct character) from insights.positions where {where})::int as characters,
                (select coalesce(sum(seconds), 0) / 3600 from insights.positions where {where} and activity <> 'IDLE')::float as hours,
                (select count(*) from insights.deaths where {where})::int as deaths,
                (select count(distinct character) from insights.positions where time > now() - $1 * interval '1 day' and ($2::int is null or version = $2)
                and ($3::text is null or context = $3) and tag is not null)::int as marked_characters""")),
            Map.entry("skills", sql("""
                with used as (
                select spell, count(*) filter (where outcome = 'CAST') as casts, count(*) filter (where outcome not in ('CAST', 'RECAST')) as failed,
                mode() within group (order by outcome) filter (where outcome not in ('CAST', 'RECAST')) as reason, count(distinct character) as characters
                from insights.casts where {where} group by spell),
                dealt as (
                select coalesce(spell, source) as spell, sum(applied) as damage, count(*) as hits, count(distinct cast_id) as landed,
                count(*) filter (where result = 'KILL') as kills, count(*) filter (where critical) as criticals
                from insights.hits where {where} and attacker = 'player' and result in ('HIT', 'KILL')
                and target_character is distinct from attacker_character group by 1),
                healed as (select coalesce(spell, source) as spell, sum(applied) as healing from insights.heals
                where {where} and healer_character is not null group by 1)
                select spell, coalesce(casts, 0)::int as casts, coalesce(failed, 0)::int as failed, reason, coalesce(characters, 0)::int as characters,
                coalesce(damage, 0)::float as damage, coalesce(hits, 0)::int as hits, coalesce(landed, 0)::int as landed, coalesce(kills, 0)::int as kills,
                coalesce(criticals, 0)::int as criticals, coalesce(healing, 0)::float as healing
                from used full join dealt using (spell) full join healed using (spell) order by damage desc nulls last limit 300""")),
            Map.entry("disciplines", sql("""
                with each as (
                select b.discipline, f.character, count(*) as fights, sum(f.seconds) as seconds, sum(damage_dealt) as dealt, sum(damage_taken) as taken,
                sum(healing_done) as healed, count(*) filter (where outcome in ('DIED', 'DOWNED')) as falls
                from insights.fights f join insights.builds b on b.id = f.build
                where {where:f} group by 1, 2 having sum(f.seconds) > 0)
                select discipline, count(*)::int as characters, sum(fights)::int as fights, avg(dealt / seconds)::float as dealt, avg(taken / seconds)::float as taken,
                avg(healed / seconds)::float as healed, (sum(falls) / sum(fights))::float as falls
                from each group by 1 order by dealt desc""")),
            // Whether a dodge was worth it: it has avoided a hit, or it began in a marked area that was about to hit.
            Map.entry("dodges", sql("""
                with rolled as (select b.discipline, count(*) as dodges, count(*) filter (where skill) as skills, count(*) filter (where avoided > 0) as avoided,
                count(*) filter (where avoided = 0 and threatened) as escaped, count(distinct d.character) as characters
                from insights.dodges d join insights.builds b on b.id = d.build where {where:d} and d.fight is not null group by 1),
                fought as (select b.discipline, sum(f.seconds) as seconds from insights.fights f join insights.builds b on b.id = f.build where {where:f} and f.dodges is not null group by 1)
                select discipline, dodges::int, skills::int, avoided::int, escaped::int, characters::int, seconds::float from rolled join fought using (discipline) where seconds > 0 order by dodges desc""")),
            Map.entry("enemies", sql("""
                with fought as (
                select target as name, count(*) filter (where result = 'KILL') as kills, 0 as deaths, 0::float as damage
                from insights.hits where {where} and attacker = 'player' and target <> 'player' group by 1
                union all select attacker, 0, 0, sum(applied) from insights.hits where {where} and target = 'player' and attacker <> 'player' group by 1
                union all select killer, 0, count(*), 0 from insights.deaths where {where} and killer <> 'player' group by 1)
                select name, sum(kills)::int as kills, sum(deaths)::int as deaths, coalesce(sum(damage), 0)::float as damage
                from fought group by 1 order by deaths desc, damage desc limit 100""")),
            Map.entry("presence", sql("""
                select (floor(x / 16) * 16)::int as x, (floor(z / 16) * 16)::int as z, sum(seconds)::float as value
                from insights.positions where {where} and context <> 'DUNGEON' and activity <> 'IDLE' group by 1, 2 order by value desc limit 20000""")),
            Map.entry("deaths", sql("""
                select (floor(x / 16) * 16)::int as x, (floor(z / 16) * 16)::int as z, count(*)::float as value
                from insights.deaths where {where} and context <> 'DUNGEON' group by 1, 2 limit 20000""")),
            Map.entry("duels", sql("""
                with killed as (
                select k.discipline as attacker, v.discipline as target, count(*) as kills from insights.deaths d
                join insights.builds k on k.id = d.killer_build join insights.builds v on v.id = d.build
                where {where:d} and d.killer_character <> d.character group by 1, 2),
                dealt as (
                select a.discipline as attacker, t.discipline as target, sum(h.applied) as damage, count(distinct (h.attacker_character, h.target_character)) as pairs
                from insights.hits h join insights.builds a on a.id = h.attacker_build join insights.builds t on t.id = h.target_build
                where {where:h} and {counts} and h.attacker_character <> h.target_character group by 1, 2)
                select attacker, target, coalesce(kills, 0)::int as kills, coalesce(damage, 0)::float as damage, coalesce(pairs, 0)::int as pairs
                from killed full join dealt using (attacker, target)""")),
            Map.entry("hunts", sql("""
                with met as (
                select b.discipline, o.key as enemy, count(*) as fights, sum((o.value->>'dealt')::float) as dealt, sum((o.value->>'taken')::float) as taken, sum((o.value->>'kills')::int) as kills
                from insights.fights f join insights.builds b on b.id = f.build cross join lateral jsonb_each(f.opponents) o
                where {where:f} and o.key not like 'player:%' group by 1, 2),
                lost as (
                select b.discipline, d.killer as enemy, count(*) as deaths from insights.deaths d join insights.builds b on b.id = d.build
                where {where:d} and d.killer <> 'player' group by 1, 2)
                select discipline, enemy, fights::int, dealt, taken, kills::int, coalesce(deaths, 0)::int as deaths from met left join lost using (discipline, enemy)
                order by fights desc limit 400""")),
            Map.entry("quests", sql("""
                with {runs}, ended as (
                select quest, character, started, bool_or(step = 'COMPLETED') as completed, bool_or(step = 'DROPPED') as dropped, max(stage) as stage,
                extract(epoch from max(time) filter (where step = 'COMPLETED') - started) as seconds
                from steps group by 1, 2, 3)
                select quest, count(*)::int as runs, count(distinct character)::int as characters, count(*) filter (where completed)::int as completed,
                count(*) filter (where dropped)::int as dropped, (mode() within group (order by stage) filter (where not completed))::int as stage,
                (percentile_cont(0.5) within group (order by seconds) filter (where completed))::float as seconds, (select max(stages) from runs where runs.quest = ended.quest)::int as stages
                from ended group by 1 order by 2 desc limit 300""")),
            Map.entry("events", sql("""
                select event, count(*)::int as runs, count(*) filter (where outcome = 'COMPLETED')::int as completed, count(*) filter (where outcome = 'FAILED')::int as failed,
                count(*) filter (where participants = 0)::int as ignored, avg(present)::float as present, avg(participants)::float as participants,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome = 'COMPLETED'))::float as seconds,
                (mode() within group (order by stage) filter (where outcome <> 'COMPLETED'))::int as stage, max(stages)::int as stages
                from insights.events where {where} group by 1 order by 2 desc limit 300""")),
            Map.entry("money", sql("""
                select source, {created}, coalesce(sum(amount) filter (where amount > 0 and transfer), 0)::float as moved,
                count(*) filter (where not transfer or amount > 0)::int as payments, count(distinct character)::int as characters from {paid} group by 1 order by created desc""")),
            Map.entry("moneydays", sql("""
                select to_char(time at time zone 'UTC', 'YYYY-MM-DD') as day, {created} from {paid} group by 1 order by 1""")),
            Map.entry("moneylevels", sql("""
                with earned as (select level / 5 * 5 as level, {created} from {paid} and character is not null group by 1),
                played as (select level / 5 * 5 as level, sum(seconds) / 3600 as hours, count(distinct character) as characters from insights.positions where {where} and activity <> 'IDLE' group by 1)
                select level, coalesce(created, 0) as created, coalesce(removed, 0) as removed, hours::float, characters::int from played left join earned using (level) where level is not null and hours > 0 order by 1""")),
            Map.entry("traded", sql("""
                select item, source, count(*)::int as trades, abs(sum(amount))::float as money, count(distinct character)::int as characters from {paid} and item is not null group by 1, 2 order by money desc limit 300""")),
            Map.entry("players", sql("""
                with {daily} select first_day, sum(accounts) filter (where day = first_day)::int as accounts,
                coalesce(sum(seconds) filter (where day = first_day) / nullif(sum(accounts) filter (where day = first_day), 0) / 60, 0)::float as minutes,
                {back:1}, {back:3}, {back:7}, {back:14}, {back:30}
                from daily cross join newest group by first_day, summed having sum(accounts) filter (where day = first_day) > 0 order by 1 desc""")),
            Map.entry("playersources", newAccounts("source")),
            Map.entry("playerkinds", newAccounts("language, platform")),
            Map.entry("playersteps", sql("""
                with {firsts} select count(*)::int as joined, count(*) filter (where asked)::int as asked, count(*) filter (where loaded)::int as loaded, count(*) filter (where stayed)::int as stayed,
                count(*) filter (where level2)::int as level2, count(*) filter (where level5)::int as level5, count(*) filter (where back)::int as back,
                (percentile_cont(0.5) within group (order by pack_seconds))::float as pack_seconds from firsts""")));

    static final Map<String, String> QUEST = Map.ofEntries(
            Map.entry("stages", sql("""
                with {runs}, visits as (select row_number() over () as id, * from steps where quest = $5 and step in ('STARTED', 'STAGE')),
                played as (select v.id, sum(p.seconds) as seconds from visits v join insights.positions p on p.character = v.character and p.time >= v.time and p.time < coalesce(v.until, now())
                where p.time > now() - $1 * interval '1 day' and p.activity <> 'IDLE' group by 1),
                died as (select v.id, count(*) as deaths from visits v join insights.deaths d on d.character = v.character and d.time >= v.time and d.time < coalesce(v.until, now()) group by 1)
                select stage::int, count(distinct (character, started))::int as reached, count(distinct (character, started)) filter (where next in ('STAGE', 'COMPLETED'))::int as passed,
                count(*) filter (where next = 'DROPPED')::int as dropped, count(*) filter (where next is null and seconds >= {stuck})::int as stuck,
                (percentile_cont(0.5) within group (order by coalesce(seconds, 0)) filter (where next in ('STAGE', 'COMPLETED')))::float as seconds, coalesce(sum(deaths), 0)::int as deaths
                from visits left join played using (id) left join died using (id) group by 1 order by 1""")));

    /** $5 is the event, or the recipe of an incident. */
    static final Map<String, String> EVENT = Map.ofEntries(
            Map.entry("summary", sql("""
                with came as (select * from insights.event_visits where {where} and event = $5),
                ran as (select * from insights.events where {where} and event = $5),
                people as (select character, count(distinct run) as runs, max(points) as points from came group by 1)
                select (select count(*) from ran)::int as runs, (select count(*) from ran where outcome = 'COMPLETED')::int as completed, (select count(*) from ran where outcome = 'FAILED')::int as failed,
                (select count(*) from ran where outcome not in ('COMPLETED', 'FAILED'))::int as interrupted, (select count(*) from ran where participants = 0)::int as ignored,
                (select count(distinct run) from came)::int as recorded, (select count(*) from came)::int as arrivals, (select count(*) from came where points > 0)::int as helped,
                (select count(*) from came where paid)::int as paid, (select count(*) from people)::int as characters, (select count(*) from people where points > 0)::int as helpers,
                (select count(*) from people where runs > 1 and points > 0)::int as returned,
                (select percentile_cont(0.5) within group (order by seconds) from ran where outcome = 'COMPLETED')::float as seconds,
                (select count(distinct character) from insights.event_visits where event = $5 and time > now() - $1 * interval '1 day' and tag is not null)::int as team""")),
            Map.entry("roles", sql("""
                with came as (select v.*, case when points = 0 then 'NONE' when support >= greatest(kills, interactions + tasks) and support > 0 then 'SUPPORT'
                when kills >= interactions + tasks and kills > 0 then 'FIGHTER' else 'TASKS' end as role from insights.event_visits v where {where:v} and v.event = $5)
                select role, count(*)::int as visits, count(distinct character)::int as characters, count(*) filter (where stayed)::int as stayed, count(*) filter (where paid)::int as paid,
                (percentile_cont(0.5) within group (order by experience) filter (where paid))::float as experience, (percentile_cont(0.5) within group (order by herone) filter (where paid))::float as herone,
                (percentile_cont(0.1) within group (order by herone) filter (where paid))::float as low, (percentile_cont(0.9) within group (order by herone) filter (where paid))::float as high
                from came group by 1 order by 2 desc""")),
            Map.entry("stages", sql("""
                with came as (select * from insights.event_visits where {where} and event = $5),
                numbers as (select generate_series(0, (select max(stages) - 1 from insights.events where {where} and event = $5)) as stage)
                select stage::int, count(*) filter (where joined <= stage and left_at >= stage)::int as there, count(*) filter (where joined = stage)::int as arrived,
                count(*) filter (where left_at = stage and not stayed)::int as gone, count(*) filter (where left_at = stage and not stayed and points > 0)::int as helpers,
                (select count(*) from insights.events where {where} and event = $5 and insights.events.stage = numbers.stage and outcome <> 'COMPLETED')::int as ended
                from numbers left join came on true group by 1 order by 1""")),
            Map.entry("after", sql("""
                with came as (select character, time + seconds * interval '1 second' as ended from insights.event_visits where {where} and event = $5 and points > 0),
                next as (select (select kind from (
                (select time, 'EVENT:' || event as kind from insights.event_visits e where e.character = came.character and e.time > ended and e.time < ended + interval '15 minutes' order by time limit 1)
                union all (select time, 'QUEST:' || quest from insights.quests q where q.character = came.character and q.time > ended and q.time < ended + interval '15 minutes' order by time limit 1)
                union all (select time + interval '3 minutes', 'ACTIVITY:' || activity from insights.positions p where p.character = came.character and p.time > ended + interval '2 minutes' and p.time < ended + interval '15 minutes' order by time limit 1)
                ) found order by time limit 1) as kind from came)
                select coalesce(kind, 'LEFT') as next, count(*)::int as amount from next group by 1 order by 2 desc limit 12""")),
            Map.entry("versions", sql("""
                with changes as (select distinct v.id, v.server, v.time, v.author from insights.versions v cross join lateral unnest(v.changed) as path
                where regexp_replace(path, '^.*/|[.]yml$', '', 'g') = $5 or starts_with($5, regexp_replace(path, '^.*/|[.]yml$', '', 'g') || '_')
                or path = 'QuestsXL/incidents.yml' and not exists (select from insights.versions o cross join lateral unnest(o.changed) as own where regexp_replace(own, '^.*/|[.]yml$', '', 'g') = $5)),
                ran as (select e.*, (select max(id) from changes c where c.server = e.server and c.id <= e.version) as content from insights.events e
                where e.event = $5 and e.time > now() - 60 * interval '1 day' and ($3::text is null or e.context = $3) and ($4 or e.tag is null)),
                came as (select ran.content, count(*) as arrivals, count(*) filter (where v.points > 0) as helped, count(*) filter (where not v.stayed) as gone
                from insights.event_visits v join ran using (run) where $4 or v.tag is null group by 1)
                select ran.content as version, min(changes.time) as time, min(changes.author) as author, count(*)::int as runs, count(*) filter (where outcome = 'COMPLETED')::int as completed,
                (percentile_cont(0.5) within group (order by ran.seconds) filter (where outcome = 'COMPLETED'))::float as seconds,
                coalesce(max(came.arrivals), 0)::int as arrivals, coalesce(max(came.helped), 0)::int as helped, coalesce(max(came.gone), 0)::int as gone
                from ran left join changes on changes.id = ran.content and changes.server = ran.server left join came on came.content is not distinct from ran.content
                group by 1 order by min(ran.time) desc limit 10""")),
            Map.entry("comparable", sql("""
                with each as (select event, count(*) as arrivals, count(*) filter (where points > 0) as helped, count(*) filter (where not stayed) as gone, avg(level) as level, count(distinct run) as runs
                from insights.event_visits where {where} group by 1),
                ends as (select event, count(*) filter (where outcome = 'COMPLETED')::float / count(*) as completed, avg(present) as present, max(stages) as stages from insights.events where {where} group by 1),
                known as (select * from each join ends using (event)), own as (select * from known where event = $5)
                select known.event, known.runs::int, known.arrivals::int, known.helped::int, known.gone::int, known.completed, known.level::float, known.present::float
                from known, own where known.event <> $5 and known.runs >= 5 and abs(known.level - own.level) <= 5 and known.present between own.present / 2 and own.present * 2
                order by abs(known.level - own.level) + abs(known.stages - own.stages) limit 6""")),
            Map.entry("runs", sql("""
                select e.run::text as run, e.time, e.version, e.outcome, e.seconds::float as seconds, e.present, e.participants, e.stage, e.stages, e.site,
                (select coalesce(jsonb_agg(jsonb_build_object('at', extract(epoch from v.time - e.time)::int, 'seconds', v.seconds::int, 'level', v.level, 'joined', v.joined, 'left', v.left_at, 'stayed', v.stayed,
                'points', v.points, 'tasks', v.tasks, 'kills', v.kills, 'interactions', v.interactions, 'support', v.support, 'paid', v.paid, 'experience', v.experience, 'herone', v.herone, 'team', v.tag is not null) order by v.time), '[]')
                from insights.event_visits v where v.run = e.run) as visits
                from insights.events e where {where:e} and e.event = $5 order by e.time desc limit 25""")));

    /** Attacks are known for every enemy, the rest only for bosses. */
    static final Map<String, String> ENEMY = Map.ofEntries(
            Map.entry("attacks", sql("""
                select coalesce(h.spell, h.source) as attack, count(*) filter (where {counts})::int as hits, count(*) filter (where h.result = 'DODGED')::int as dodged,
                count(*) filter (where h.result = 'KILL')::int as kills, coalesce(sum(h.applied), 0)::float as damage,
                (percentile_cont(0.5) within group (order by h.applied / nullif((f.attributes->>'max_health')::float, 0)) filter (where {counts}))::float as share
                from insights.hits h left join insights.fights f on f.id = h.fight
                where {where:h} and h.attacker = $5 and h.target = 'player' and h.result in ('HIT', 'KILL', 'DODGED') group by 1 order by damage desc limit 100""")),
            Map.entry("tries", sql("""
                select players, count(*)::int as tries, count(*) filter (where outcome = 'DEFEATED')::int as won,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome = 'DEFEATED'))::float as seconds,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome <> 'DEFEATED'))::float as lasted,
                (percentile_cont(0.5) within group (order by health) filter (where outcome <> 'DEFEATED'))::float as health
                from insights.boss_moments where {where} and boss = $5 and kind = 'END' group by 1 order by 1""")),
            Map.entry("phases", sql("""
                with steps as (select *, lead(seconds) over run as until, lead(kind) over run as next, lead(outcome) over run as ending from insights.boss_moments
                where {where} and boss = $5 and kind in ('START', 'PHASE', 'END') window run as (partition by try order by seconds, kind = 'END', phase)),
                knelt as (select phase, count(*) as kneels from insights.boss_moments where {where} and boss = $5 and kind = 'KNEELS' group by 1)
                select phase, count(*)::int as reached, count(*) filter (where next = 'PHASE' or ending = 'DEFEATED')::int as passed,
                (percentile_cont(0.5) within group (order by until - seconds) filter (where next = 'PHASE' or ending = 'DEFEATED'))::float as seconds,
                coalesce(max(kneels), 0)::int as kneels from steps left join knelt using (phase) where kind <> 'END' group by 1 order by 1""")),
            Map.entry("scenes", sql("""
                select name, count(*)::int as times, count(*) filter (where outcome = 'STOPPED')::int as stopped, count(*) filter (where outcome = 'COMPLETED')::int as completed,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome = 'STOPPED'))::float as seconds,
                (avg(control / nullif(damage + control, 0)) filter (where outcome = 'STOPPED'))::float as control,
                (percentile_cont(0.5) within group (order by damage + control) filter (where outcome = 'COMPLETED'))::float as progress
                from insights.boss_moments where {where} and boss = $5 and kind = 'SCENE' group by 1 order by 2 desc""")),
            Map.entry("helpers", sql("""
                select name, count(*)::int as amount, count(*) filter (where outcome = 'KILLED')::int as killed,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome = 'KILLED'))::float as seconds,
                (percentile_cont(0.5) within group (order by seconds) filter (where outcome <> 'KILLED'))::float as lasted
                from insights.boss_moments where {where} and boss = $5 and kind = 'HELPER' group by 1 order by 2 desc""")));

    static final Map<String, String> SKILL = Map.ofEntries(
            Map.entry("uses", sql("""
                select c.outcome, count(*)::int as amount from insights.casts c where {where:c} and c.spell = $5 group by 1 order by 2 desc""")),
            Map.entry("results", sql("""
                select h.result, count(*)::int as amount {dealtBySkill} group by 1 order by 2 desc""")),
            Map.entry("spread", sql("""
                with each as (select sum(h.applied) as damage {dealtBySkill} and {counts} group by coalesce(h.cast_id::text, h.ctid::text || h.tableoid::text)),
                ends as (select min(damage) as low, max(damage) as high from each)
                select width_bucket(damage, low, high + 0.001, 16) as bar, count(*)::int as amount, min(low)::float as low, max(high)::float as high,
                (select percentile_cont(0.5) within group (order by damage) from each)::float as middle
                from each, ends where high > low group by 1 order by 1""")),
            Map.entry("disciplines", sql("""
                with used as (select b.discipline as name, count(*) as uses, count(distinct c.character) as characters from insights.casts c join insights.builds b on b.id = c.build
                where {where:c} and c.spell = $5 and c.outcome = 'CAST' group by 1),
                dealt as (select b.discipline as name, sum(h.applied) as damage, count(*) as hits, count(distinct h.cast_id) as landed
                from insights.hits h join insights.builds b on b.id = h.attacker_build where {where:h} and {skill:h} and {counts}
                and h.target_character is distinct from h.attacker_character group by 1)
                select name, coalesce(uses, 0)::int as uses, coalesce(characters, 0)::int as characters, coalesce(damage, 0)::float as damage, coalesce(hits, 0)::int as hits, coalesce(landed, 0)::int as landed
                from used full join dealt using (name)""")),
            Map.entry("levels", sql("""
                with used as (select c.level / 5 * 5 as level, count(*) as uses from insights.casts c where {where:c} and c.spell = $5 and c.outcome = 'CAST' group by 1),
                dealt as (select h.attacker_level / 5 * 5 as level, sum(h.applied) as damage, count(*) as hits, count(distinct h.cast_id) as landed {dealtBySkill} and {counts} group by 1)
                select level, coalesce(uses, 0)::int as uses, coalesce(damage, 0)::float as damage, coalesce(hits, 0)::int as hits, coalesce(landed, 0)::int as landed
                from used full join dealt using (level)""")),
            Map.entry("versions", sql("""
                with used as (select c.version, count(*) as uses from insights.casts c where {where:c} and c.spell = $5 and c.outcome = 'CAST' group by 1),
                dealt as (select h.version, sum(h.applied) as damage, count(*) as hits, count(distinct h.cast_id) as landed {dealtBySkill} and {counts} group by 1)
                select version, coalesce(uses, 0)::int as uses, coalesce(damage, 0)::float as damage, coalesce(hits, 0)::int as hits, coalesce(landed, 0)::int as landed
                from used full join dealt using (version)""")),
            Map.entry("targets", sql("""
                select coalesce(b.discipline, h.target) as name, h.target = 'player' as player, coalesce(sum(h.applied) filter (where {counts}), 0)::float as damage,
                count(*) filter (where {counts})::int as hits, count(*) filter (where not {counts})::int as stopped, count(*) filter (where h.result = 'KILL')::int as kills
                from insights.hits h left join insights.builds b on b.id = h.target_build where {where:h} and {skill:h} and h.attacker = 'player'
                and h.target_character is distinct from h.attacker_character group by 1, 2 order by hits desc limit 100""")),
            Map.entry("heals", sql("""
                select h.target = 'player' as player, h.target_character is not distinct from h.healer_character as self, count(*)::int as amount, coalesce(sum(h.applied), 0)::float as healing,
                coalesce(sum(h.amount - h.applied), 0)::float as wasted from insights.heals h where {where:h} and {skill:h} and h.healer_character is not null group by 1, 2""")),
            Map.entry("effects", sql("""
                select e.effect, count(*)::int as amount, avg(e.seconds)::float as seconds, mode() within group (order by e.ended) as ended
                from insights.effects e where {where:e} and e.spell = $5 group by 1 order by 2 desc limit 30""")));

    static final Map<String, String> CHANGE = Map.ofEntries(
            Map.entry("skills", sql("""
                with {own}, used as (select c.spell as name, {after:c}, count(*) as uses from insights.casts c {period:c:c.spell} and c.outcome = 'CAST' group by 1, 2),
                dealt as (select coalesce(h.spell, h.source) as name, {after:h}, sum(h.applied) as damage, count(*) as hits, count(distinct h.cast_id) as landed
                from insights.hits h {period:h:coalesce(h.spell, h.source)} and h.attacker = 'player' and {counts} and h.target_character is distinct from h.attacker_character group by 1, 2),
                healed as (select coalesce(e.spell, e.source) as name, {after:e}, sum(e.applied) as healing from insights.heals e {period:e:coalesce(e.spell, e.source)} and e.healer_character is not null group by 1, 2)
                select name, after, coalesce(uses, 0)::int as uses, coalesce(damage, 0)::float as damage, coalesce(hits, 0)::int as hits, coalesce(landed, 0)::int as landed, coalesce(healing, 0)::float as healing
                from used full join dealt using (name, after) full join healed using (name, after)""")),
            Map.entry("disciplines", sql("""
                with {own}, each as (select b.discipline as name, {after:f}, f.character, count(*) as fights, sum(f.seconds) as seconds, sum(f.damage_dealt) as dealt,
                count(*) filter (where f.outcome in ('DIED', 'DOWNED')) as falls
                from insights.fights f join insights.builds b on b.id = f.build {period:f:b.discipline} group by 1, 2, 3 having sum(f.seconds) > 0)
                select name, after, sum(fights)::int as fights, count(*)::int as characters, avg(dealt / seconds)::float as dealt, (sum(falls) / sum(fights))::float as falls from each group by 1, 2""")),
            Map.entry("enemies", sql("""
                with {own}, met as (select o.key as name, {after:f}, count(*) as fights, sum((o.value->>'taken')::float) as taken
                from insights.fights f cross join lateral jsonb_each(f.opponents) o {period:f:o.key} and o.key not like 'player:%' group by 1, 2),
                lost as (select d.killer as name, {after:d}, count(*) as deaths from insights.deaths d {period:d:d.killer} and d.killer <> 'player' group by 1, 2)
                select name, after, fights::int, taken, coalesce(deaths, 0)::int as deaths from met left join lost using (name, after)""")),
            Map.entry("quests", sql("""
                with {own}, started as (select q.quest as name, {after:q}, q.character, q.started from insights.quests q {period:q:q.quest} and q.step = 'STARTED')
                select name, after, count(*)::int as runs, count(*) filter (where exists (select from insights.quests done where done.step = 'COMPLETED'
                and (done.quest, done.character, done.started) = (started.name, started.character, started.started)))::int as completed from started group by 1, 2""")),
            Map.entry("events", sql("""
                with {own} select e.event as name, {after:e}, count(*)::int as runs, count(*) filter (where e.outcome = 'COMPLETED')::int as completed, sum(e.present)::int as present, sum(e.participants)::int as participants
                from insights.events e {period:e:e.event or starts_with(e.event, own.name || '_')} group by 1, 2""")),
            Map.entry("money", sql("""
                with {own} select p.source as name, {after:p}, coalesce(sum(p.amount) filter (where p.amount > 0), 0)::float as created, coalesce(-sum(p.amount) filter (where p.amount < 0), 0)::float as removed
                from insights.payments p {period:p:null} and p.currency = 'herone' and not p.transfer group by 1, 2""")));

    private InsightQueries() {
    }

    /** New accounts by what they share. Who came back only counts among those whose day for it is over. */
    private static String newAccounts(String columns) {
        return sql("""
                with {daily}, cohorts as (select first_day, COLUMNS, sum(accounts) filter (where day = first_day) as size,
                coalesce(sum(accounts) filter (where day = first_day + 1), 0) as after1, coalesce(sum(accounts) filter (where day = first_day + 7), 0) as after7
                from daily group by first_day, COLUMNS having sum(accounts) filter (where day = first_day) > 0),
                {firsts}, packs as (select COLUMNS, count(*) as joined, count(*) filter (where loaded) as loaded from firsts group by COLUMNS)
                select COLUMNS, sum(size)::int as accounts,
                coalesce(sum(size) filter (where first_day + 1 <= summed), 0)::int as of1, coalesce(sum(after1) filter (where first_day + 1 <= summed), 0)::int as back1,
                coalesce(sum(size) filter (where first_day + 7 <= summed), 0)::int as of7, coalesce(sum(after7) filter (where first_day + 7 <= summed), 0)::int as back7,
                coalesce(max(joined), 0)::int as joined, coalesce(max(loaded), 0)::int as loaded
                from cohorts cross join newest left join packs using (COLUMNS) group by COLUMNS order by accounts desc limit 200""".replace("COLUMNS", columns));
    }

    /** Fills in the parts that several queries share. */
    private static String sql(String text) {
        String filled = PART.matcher(text).replaceAll(match -> Matcher.quoteReplacement(part(match.group(1), match.group(2), match.group(3))));
        return filled.equals(text) ? text : sql(filled);
    }

    private static String part(String name, String table, String value) {
        String of = table == null ? "" : table + ".";
        return switch (name) {
            case "where" -> "TIME > now() - $1 * interval '1 day' and ($2::int is null or VERSION = $2) and ($3::text is null or CONTEXT = $3) and ($4 or TAG is null)"
                    .replace("TIME", of + "time").replace("VERSION", of + "version").replace("CONTEXT", of + "context").replace("TAG", of + "tag");
            // Attacks without a skill of their own only have a source.
            case "skill" -> "(" + of + "spell = $5 or " + of + "spell is null and " + of + "source = $5)";
            case "after" -> of + "time >= $1::timestamptz as after";
            case "period" -> "left join own on own.name = " + value + " where " + of + "time >= coalesce(own.since, $1::timestamptz - $2 * interval '1 day') and " + of
                    + "time < coalesce(own.until, $1::timestamptz + $2 * interval '1 day') and ($3::text is null or " + of + "context = $3) and ($4 or " + of
                    + "tag is null) and " + of + "server = $5";
            case "stuck" -> "1200";
            // Who came back after so many days is only known once that day is summed up. Until then there is no value.
            case "back" -> "case when first_day + DAYS <= summed then coalesce(sum(accounts) filter (where day = first_day + DAYS), 0)::int end as backDAYS".replace("DAYS", table);
            default -> {
                String part = PARTS.get(name);
                if (part == null) throw new IllegalStateException("Unknown part " + name);
                yield part;
            }
        };
    }
}
