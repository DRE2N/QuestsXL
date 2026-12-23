package de.erethon.questsxl.gui;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.ContentGuide;
import de.erethon.questsxl.livingworld.Explorable;
import de.erethon.questsxl.livingworld.ExplorationSet;
import de.erethon.questsxl.livingworld.PlayerExplorer;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsManager;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaTemplate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** The explorer window: found places by area, watchtowers and courses. A click on a known place shows the way there. */
public final class ExplorerDialog {

    private static final int ROWS = 10;
    private static final int PLACES = 0;
    private static final int TOWERS = 1;
    private static final int COURSES = 2;
    private static final int TABS = 3;
    private static final TextColor GOLD = TextColor.color(0xF0C878);
    private static final TextColor LIGHT = TextColor.color(0xF1ECE2);
    private static final TextColor MUTED = TextColor.color(0xC3C9C8);
    private static final TextColor DIM = TextColor.color(0x8E9896);

    private static RheaTemplate[] templates;
    private static Rhea rhea;

    private record Row(Component name, Component detail, List<Component> hover, @Nullable Consumer<Player> action) {}

    private final Player player;
    private final QuestsXL plugin = QuestsXL.get();
    private final PlayerExplorer explorer;
    private final WorldPointsConfig config = plugin.getWorldPointsManager().getConfig();
    private final boolean german;

    private ExplorerDialog(Player player, PlayerExplorer explorer) {
        this.player = player;
        this.explorer = explorer;
        this.german = player.locale().getLanguage().equals("de");
    }

    public static void open(@NotNull Player player) {
        open(player, PLACES, null, 0);
    }

    private static void open(Player player, int tab, @Nullable String area, int page) {
        QPlayer qPlayer = QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null || qPlayer.getExplorer() == null) {
            player.closeDialog();
            return;
        }
        new ExplorerDialog(player, qPlayer.getExplorer()).show(tab, area, page);
    }

    private static void load() {
        if (templates != null) return;
        RheaTemplate[] loaded = new RheaTemplate[TABS];
        for (int tab = 0; tab < TABS; tab++) {
            try {
                loaded[tab] = RheaTemplate.read(QuestsXL.get(), "rhea/templates/explorer-" + tab + ".json");
            } catch (Exception ex) {
                throw new IllegalStateException("Missing explorer window template " + tab, ex);
            }
        }
        rhea = new Rhea(QuestsXL.get());
        templates = loaded;
    }

    private void show(int tab, @Nullable String area, int page) {
        load();
        ExplorationSet set = area == null ? null : plugin.getExploration().getSets().stream()
                .filter(candidate -> candidate.id().equals(area)).findFirst().orElse(null);
        List<Row> rows = switch (tab) {
            case TOWERS -> towers(page);
            case COURSES -> courses(page);
            default -> set == null ? areas() : places(set, page);
        };
        int pages = Math.max(1, (rows.size() + ROWS - 1) / ROWS);
        int shown = Math.clamp(page, 0, pages - 1);

        Rhea.DialogBuilder dialog = rhea.dialog(templates[tab], text("title"), text("close"));
        header(dialog);
        for (int index = 0; index < TABS; index++) {
            int target = index;
            dialog.slot("tab-name:" + index, text("tab." + index).color(index == tab ? GOLD : LIGHT));
            dialog.slot("tab-count:" + index, count(index).color(MUTED));
            dialog.action("tab:" + index, clicked -> open(clicked, target, null, 0));
        }
        dialog.slot("heading", rows.isEmpty() ? text("empty." + tab).color(MUTED)
                : set != null ? name(set.displayName().get()).color(LIGHT) : text("tab." + tab).color(LIGHT));

        for (int index = 0; index < ROWS; index++) {
            int position = shown * ROWS + index;
            if (position >= rows.size()) {
                dialog.slot("row-name:" + index, Component.empty());
                dialog.slot("row-detail:" + index, Component.empty());
                continue;
            }
            Row row = rows.get(position);
            dialog.slot("row-name:" + index, row.name());
            dialog.slot("row-detail:" + index, row.detail());
            Component hover = row.name();
            for (Component line : row.hover()) hover = hover.append(Component.newline()).append(line);
            dialog.hover("row:" + index, hover);
            if (row.action() != null) dialog.action("row:" + index, row.action());
        }
        dialog.slot("pages", pages == 1 ? Component.empty() : Component.text((shown + 1) + " / " + pages, MUTED));
        dialog.slot("previous-label", shown == 0 ? Component.empty() : Component.text("‹", GOLD));
        dialog.slot("next-label", shown == pages - 1 ? Component.empty() : Component.text("›", GOLD));
        if (shown > 0) dialog.action("previous", clicked -> open(clicked, tab, area, shown - 1));
        if (shown < pages - 1) dialog.action("next", clicked -> open(clicked, tab, area, shown + 1));
        // An area is a step of its own, so the arrow leads from its places back to all areas.
        dialog.route(set == null ? "explorer" : "explorer-area", clicked -> open(clicked, tab, area, shown)).show(player);
    }

    private void header(Rhea.DialogBuilder dialog) {
        int found = plugin.getWorldPointsManager().countFound(explorer);
        WorldPointsConfig.Title title = config.title(found);
        WorldPointsConfig.Title next = config.nextTitle(found);
        dialog.slot("title", title == null ? text("title") : Component.text(title.name().get(german)));
        dialog.slot("summary", text("found", Component.text(found)).color(GOLD));
        dialog.slot("goal", next == null ? Component.empty() : text("next", Component.text(next.from() - found),
                Component.text(next.name().get(german))).color(MUTED));
    }

    private Component count(int tab) {
        int done = 0;
        int total = 0;
        switch (tab) {
            case TOWERS -> {
                for (WorldPointsConfig.Watchtower tower : config.openWatchtowers()) {
                    total++;
                    if (explorer.hasClimbed(tower.id())) done++;
                }
            }
            case COURSES -> {
                for (WorldPointsConfig.Course course : config.openCourses()) {
                    total++;
                    if (explorer.getCourseTime(course.id()) != null) done++;
                }
            }
            default -> {
                for (Explorable explorable : plugin.getExploration().getAllExplorables()) {
                    if (!explorable.countsForProgress()) continue;
                    total++;
                    if (explorer.hasExplored(explorable)) done++;
                }
            }
        }
        return text("progress", Component.text(done), Component.text(total));
    }

    private List<Row> areas() {
        List<ExplorationSet> sets = new ArrayList<>(plugin.getExploration().getSets());
        sets.sort(Comparator.comparingDouble(set -> distance(set.averageLocation())));
        List<Row> rows = new ArrayList<>();
        for (ExplorationSet set : sets) {
            int total = 0;
            int done = 0;
            for (Explorable explorable : set.entries()) {
                if (!explorable.countsForProgress()) continue;
                total++;
                if (explorer.hasExplored(explorable)) done++;
            }
            if (total == 0) continue;
            Component progress = text("progress", Component.text(done), Component.text(total));
            List<Component> hover = new ArrayList<>();
            if (set.description() != null) hover.add(name(set.description().get()).colorIfAbsent(MUTED));
            rows.add(new Row(name(set.displayName().get()).color(done == total ? GOLD : LIGHT),
                    withDistance(progress, set.averageLocation()), hover, clicked -> open(clicked, PLACES, set.id(), 0)));
        }
        return rows;
    }

    private List<Row> places(ExplorationSet set, int page) {
        List<Explorable> places = new ArrayList<>(set.entries());
        places.removeIf(explorable -> !explorable.countsForProgress());
        places.sort(Comparator.comparing((Explorable explorable) -> !explorer.hasExplored(explorable))
                .thenComparing(explorable -> !explorer.isRevealed(explorable)).thenComparing(Explorable::id));
        List<Row> rows = new ArrayList<>();
        for (Explorable place : places) {
            boolean explored = explorer.hasExplored(place);
            if (!explored && !explorer.isRevealed(place)) {
                rows.add(new Row(text("unknown").color(DIM), Component.empty(), List.of(text("unknown.hint").color(MUTED)), null));
                continue;
            }
            List<Component> description = new ArrayList<>();
            if (explored && place.description() != null) description.add(name(place.description().get()).colorIfAbsent(MUTED));
            rows.add(place("place:" + place.id(), name(place.displayName().get()), explored ? GOLD : LIGHT,
                    text(explored ? "discovered" : "seen"), description, place.location(), PLACES, set.id(), page));
        }
        return rows;
    }

    private List<Row> towers(int page) {
        List<WorldPointsConfig.Watchtower> towers = new ArrayList<>(config.openWatchtowers());
        towers.sort(Comparator.comparingDouble(tower -> distance(tower.location())));
        List<Row> rows = new ArrayList<>();
        for (WorldPointsConfig.Watchtower tower : towers) {
            boolean climbed = explorer.hasClimbed(tower.id());
            rows.add(place("tower:" + tower.id(), Component.text(tower.name().get(german)), climbed ? GOLD : LIGHT,
                    text(climbed ? "tower.climbed" : "tower.open"), climbed ? List.of() : List.of(text("tower.hint").color(MUTED)),
                    tower.location(), TOWERS, null, page));
        }
        return rows;
    }

    private List<Row> courses(int page) {
        List<WorldPointsConfig.Course> courses = new ArrayList<>(config.openCourses());
        courses.sort(Comparator.comparingDouble(course -> distance(course.gate(0))));
        List<Row> rows = new ArrayList<>();
        for (WorldPointsConfig.Course course : courses) {
            Long best = explorer.getCourseTime(course.id());
            long good = course.goodSeconds() * 1000L;
            Component goal = Component.text(WorldPointsManager.time(good));
            List<Component> hover = new ArrayList<>();
            hover.add(text(course.type() == WorldPointsConfig.CourseType.FLIGHT ? "course.flight" : "course.ride").color(LIGHT));
            if (best == null || best > good) hover.add(text("course.hint").color(MUTED));
            rows.add(place("course:" + course.id(), Component.text(course.name().get(german)),
                    best != null && best <= good ? GOLD : LIGHT,
                    best == null ? text("course.open", goal) : text("course.best", Component.text(WorldPointsManager.time(best)), goal),
                    hover, course.gate(0), COURSES, null, page));
        }
        return rows;
    }

    /** A place the player can be guided to. */
    private Row place(String id, Component name, TextColor color, Component state, List<Component> description,
                      @Nullable Location location, int tab, @Nullable String area, int page) {
        ContentGuide guide = explorer.getContentGuide();
        boolean tracking = guide.isTracking(id);
        List<Component> hover = new ArrayList<>(description);
        Consumer<Player> action = null;
        if (location != null && location.getWorld() == player.getWorld()) {
            hover.add(text(tracking ? "untrack" : "track").color(DIM));
            action = clicked -> {
                if (guide.isTracking(id)) {
                    guide.stopTracking();
                } else {
                    guide.track(id, name, location);
                }
                open(clicked, tab, area, page);
            };
        }
        return new Row(name.color(color), withDistance(tracking ? text("tracking").color(GOLD) : state, location), hover, action);
    }

    private Component withDistance(Component text, @Nullable Location location) {
        double distance = distance(location);
        Component shown = text.colorIfAbsent(MUTED);
        return distance == Double.MAX_VALUE ? shown
                : Component.empty().append(shown).append(Component.text(", ", MUTED))
                .append(text("distance", Component.text(Math.round(distance))).color(MUTED));
    }

    private double distance(@Nullable Location location) {
        return location == null || location.getWorld() != player.getWorld() ? Double.MAX_VALUE : location.distance(player.getLocation());
    }

    private Component text(String key, Component... arguments) {
        return name(Component.translatable("qxl.explorer." + key, arguments));
    }

    private Component name(Component component) {
        return ChronicleDialog.printable(ChronicleDialog.localize(player, component));
    }
}
