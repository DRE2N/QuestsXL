package de.erethon.questsxl.common;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Contains common messages that are used throughout the plugin.
 * Hardcoded because I don't care enough.
 */
public class CommonMessages {

    private final Map<String, Map<Locale, String>> messages = new HashMap<>();

    public CommonMessages() {
        // Keys are prefixed with "qxl" automatically by the QMessageHandler
        registerMessage("error", Locale.ENGLISH, QuestsXL.ERROR + "<gray>An internal error occurred. Please report this to an administrator. Error: <red><arg:0> <dark_gray> | <arg:1>");
        registerMessage("error", Locale.GERMAN, QuestsXL.ERROR + "<gray>Ein interner Fehler ist aufgetreten. Bitte melde dies einem Administrator. Fehler: <red><arg:0> <dark_gray> | <arg:1>");
        registerMessage("explorable.discovered", Locale.ENGLISH, QuestsXL.EXPLORATION + "<gray>You discovered <arg:0>!");
        registerMessage("explorable.discovered", Locale.GERMAN, QuestsXL.EXPLORATION + "<gray>Du hast <arg:0><gray>entdeckt!");
        registerMessage("guide.undiscovered", Locale.ENGLISH, "Something undiscovered");
        registerMessage("guide.undiscovered", Locale.GERMAN, "Etwas Unentdecktes");
        registerMessage("guide.respawn", Locale.ENGLISH, "Waypoint <arg:0>");
        registerMessage("guide.respawn", Locale.GERMAN, "Wegpunkt <arg:0>");
        registerMessage("guide.chest", Locale.ENGLISH, "A hidden chest");
        registerMessage("guide.chest", Locale.GERMAN, "Eine versteckte Truhe");
        registerMessage("incident.left", Locale.ENGLISH, "Time left: <arg:0>");
        registerMessage("incident.left", Locale.GERMAN, "Restzeit: <arg:0>");
        registerMessage("qxl.explorable.poi.discovered", Locale.ENGLISH, "<gray>You discovered a point of interest: <white><arg:0><gray>!");
        registerMessage("qxl.explorable.poi.discovered", Locale.GERMAN, "<gray>Du hast eine Sehenswürdigkeit entdeckt: <white><arg:0><gray>!");
        registerMessage("explorable.respawn.unlocked", Locale.ENGLISH, "<gray>Unlocked waypoint: <yellow>⌂<gray> <arg:0>");
        registerMessage("explorable.respawn.unlocked", Locale.GERMAN, "<gray>Wegpunkt freigeschaltet: <yellow>⌂<gray> <arg:0>");
        registerMessage("explorationset.completed", Locale.ENGLISH, QuestsXL.EXPLORATION + "<gray>You completed <arg:0>!");
        registerMessage("explorationset.completed", Locale.GERMAN, QuestsXL.EXPLORATION + "<gray>Du hast <arg:0> <gray>abgeschlossen!");
        registerMessage("qxl.respawn.location", Locale.ENGLISH, QuestsXL.EXPLORATION + "<gray>Respawning at <arg:0>");
        registerMessage("qxl.respawn.location", Locale.GERMAN, QuestsXL.EXPLORATION + "<gray>Respawne bei <arg:0>");

        // Watchtowers, courses and the explorer window
        registerMessage("worldpoints.tower.climbed", Locale.ENGLISH, "<gold>⌂ <gray>You climbed <yellow><arg:0></yellow>!");
        registerMessage("worldpoints.tower.climbed", Locale.GERMAN, "<gold>⌂ <gray>Du hast <yellow><arg:0></yellow> erklommen!");
        registerMessage("worldpoints.tower.panorama", Locale.ENGLISH, "<gray>You can make out <yellow><arg:0></yellow> places from up here. They are marked in <yellow>/exploration</yellow>.");
        registerMessage("worldpoints.tower.panorama", Locale.GERMAN, "<gray>Von hier oben erkennst du <yellow><arg:0></yellow> Orte. Sie sind unter <yellow>/exploration</yellow> vermerkt.");
        registerMessage("worldpoints.course.start", Locale.ENGLISH, "<gray>Course: <yellow><arg:0></yellow>. Good time: <yellow><arg:1></yellow>. The clock starts when you leave the ring.");
        registerMessage("worldpoints.course.start", Locale.GERMAN, "<gray>Strecke: <yellow><arg:0></yellow>. Gute Zeit: <yellow><arg:1></yellow>. Die Uhr läuft, sobald du den Ring verlässt.");
        registerMessage("worldpoints.course.status", Locale.ENGLISH, "<gold><arg:0></gold> <gray>Ring <white><arg:1>/<arg:2></white> <yellow><arg:3>");
        registerMessage("worldpoints.course.status", Locale.GERMAN, "<gold><arg:0></gold> <gray>Ring <white><arg:1>/<arg:2></white> <yellow><arg:3>");
        registerMessage("worldpoints.course.left", Locale.ENGLISH, "<gray>You left the course. Return to the first ring to try again.");
        registerMessage("worldpoints.course.left", Locale.GERMAN, "<gray>Du hast die Strecke verlassen. Zurück zum ersten Ring, um es nochmal zu versuchen.");
        registerMessage("worldpoints.course.timeout", Locale.ENGLISH, "<gray>That took too long. Return to the first ring to try again.");
        registerMessage("worldpoints.course.timeout", Locale.GERMAN, "<gray>Das hat zu lange gedauert. Zurück zum ersten Ring, um es nochmal zu versuchen.");
        registerMessage("worldpoints.course.finished", Locale.ENGLISH, "<gold>★ <gray>You finished <yellow><arg:0></yellow> in <yellow><arg:1></yellow>.");
        registerMessage("worldpoints.course.finished", Locale.GERMAN, "<gold>★ <gray>Du hast <yellow><arg:0></yellow> in <yellow><arg:1></yellow> geschafft.");
        registerMessage("worldpoints.course.best", Locale.ENGLISH, "<gray>Your best time so far. Before: <yellow><arg:0></yellow>.");
        registerMessage("worldpoints.course.best", Locale.GERMAN, "<gray>Deine bisher beste Zeit. Vorher: <yellow><arg:0></yellow>.");
        registerMessage("worldpoints.course.goal", Locale.ENGLISH, "<gray>Finish within <yellow><arg:0></yellow> for a second mastery point.");
        registerMessage("worldpoints.course.goal", Locale.GERMAN, "<gray>Schaffe es in <yellow><arg:0></yellow> für einen zweiten Meisterschaftspunkt.");
        registerMessage("explorer.title", Locale.ENGLISH, "Explorer");
        registerMessage("explorer.title", Locale.GERMAN, "Entdecker");
        registerMessage("explorer.close", Locale.ENGLISH, "Close");
        registerMessage("explorer.close", Locale.GERMAN, "Schließen");
        registerMessage("explorer.found", Locale.ENGLISH, "<arg:0> discoveries");
        registerMessage("explorer.found", Locale.GERMAN, "<arg:0> Entdeckungen");
        registerMessage("explorer.next", Locale.ENGLISH, "<arg:0> more until <arg:1>");
        registerMessage("explorer.next", Locale.GERMAN, "Noch <arg:0> bis <arg:1>");
        registerMessage("explorer.tab.0", Locale.ENGLISH, "Places");
        registerMessage("explorer.tab.0", Locale.GERMAN, "Orte");
        registerMessage("explorer.tab.1", Locale.ENGLISH, "Watchtowers");
        registerMessage("explorer.tab.1", Locale.GERMAN, "Wachtürme");
        registerMessage("explorer.tab.2", Locale.ENGLISH, "Courses");
        registerMessage("explorer.tab.2", Locale.GERMAN, "Strecken");
        registerMessage("explorer.progress", Locale.ENGLISH, "<arg:0> of <arg:1>");
        registerMessage("explorer.progress", Locale.GERMAN, "<arg:0> von <arg:1>");
        registerMessage("explorer.distance", Locale.ENGLISH, "<arg:0> m");
        registerMessage("explorer.distance", Locale.GERMAN, "<arg:0> m");
        registerMessage("explorer.unknown", Locale.ENGLISH, "Undiscovered place");
        registerMessage("explorer.unknown", Locale.GERMAN, "Unentdeckter Ort");
        registerMessage("explorer.unknown.hint", Locale.ENGLISH, "A watchtower nearby may show you where it is.");
        registerMessage("explorer.unknown.hint", Locale.GERMAN, "Ein Wachturm in der Nähe zeigt dir vielleicht, wo er liegt.");
        registerMessage("explorer.discovered", Locale.ENGLISH, "Discovered");
        registerMessage("explorer.discovered", Locale.GERMAN, "Entdeckt");
        registerMessage("explorer.seen", Locale.ENGLISH, "Seen from a watchtower");
        registerMessage("explorer.seen", Locale.GERMAN, "Von einem Wachturm gesehen");
        registerMessage("explorer.track", Locale.ENGLISH, "Click to be shown the way.");
        registerMessage("explorer.track", Locale.GERMAN, "Klicke, um dir den Weg zeigen zu lassen.");
        registerMessage("explorer.untrack", Locale.ENGLISH, "You are being shown the way. Click to stop.");
        registerMessage("explorer.untrack", Locale.GERMAN, "Dir wird der Weg gezeigt. Klicke, um das zu beenden.");
        registerMessage("explorer.tracking", Locale.ENGLISH, "On your way");
        registerMessage("explorer.tracking", Locale.GERMAN, "Unterwegs");
        registerMessage("explorer.tower.climbed", Locale.ENGLISH, "Climbed");
        registerMessage("explorer.tower.climbed", Locale.GERMAN, "Erklommen");
        registerMessage("explorer.tower.open", Locale.ENGLISH, "Not climbed yet");
        registerMessage("explorer.tower.open", Locale.GERMAN, "Noch nicht erklommen");
        registerMessage("explorer.tower.hint", Locale.ENGLISH, "Climb to the top for a mastery point, a waypoint and a view of the places around it.");
        registerMessage("explorer.tower.hint", Locale.GERMAN, "Steig bis ganz nach oben für einen Meisterschaftspunkt, einen Wegpunkt und den Blick auf die Orte ringsum.");
        registerMessage("explorer.course.flight", Locale.ENGLISH, "Flight course");
        registerMessage("explorer.course.flight", Locale.GERMAN, "Flugstrecke");
        registerMessage("explorer.course.ride", Locale.ENGLISH, "Riding course");
        registerMessage("explorer.course.ride", Locale.GERMAN, "Reitstrecke");
        registerMessage("explorer.course.best", Locale.ENGLISH, "Best <arg:0>, good <arg:1>");
        registerMessage("explorer.course.best", Locale.GERMAN, "Beste <arg:0>, gut <arg:1>");
        registerMessage("explorer.course.open", Locale.ENGLISH, "Good time <arg:0>");
        registerMessage("explorer.course.open", Locale.GERMAN, "Gute Zeit <arg:0>");
        registerMessage("explorer.course.hint", Locale.ENGLISH, "One mastery point for finishing, another for a good time. Start in the first ring.");
        registerMessage("explorer.course.hint", Locale.GERMAN, "Ein Meisterschaftspunkt fürs Ankommen, einer für eine gute Zeit. Starte im ersten Ring.");
        registerMessage("explorer.empty.0", Locale.ENGLISH, "No areas to explore yet.");
        registerMessage("explorer.empty.0", Locale.GERMAN, "Noch keine Gebiete zum Erkunden.");
        registerMessage("explorer.empty.1", Locale.ENGLISH, "No watchtowers yet.");
        registerMessage("explorer.empty.1", Locale.GERMAN, "Noch keine Wachtürme.");
        registerMessage("explorer.empty.2", Locale.ENGLISH, "No courses yet.");
        registerMessage("explorer.empty.2", Locale.GERMAN, "Noch keine Strecken.");

        // Travel between waypoints
        registerMessage("travel.title", Locale.ENGLISH, "Fast travel");
        registerMessage("travel.title", Locale.GERMAN, "Schnellreise");
        registerMessage("travel.origin", Locale.ENGLISH, "<gray>Waypoint: <white><arg:0>");
        registerMessage("travel.origin", Locale.GERMAN, "<gray>Wegpunkt: <white><arg:0>");
        registerMessage("travel.balance", Locale.ENGLISH, "<gray>Balance: <gold><arg:0> herone");
        registerMessage("travel.balance", Locale.GERMAN, "<gray>Guthaben: <gold><arg:0> Herone");
        registerMessage("travel.empty", Locale.ENGLISH, "<gray>No other waypoints yet.");
        registerMessage("travel.empty", Locale.GERMAN, "<gray>Noch keine weiteren Wegpunkte.");
        registerMessage("travel.option", Locale.ENGLISH, "<arg:0> herone · <arg:1>");
        registerMessage("travel.option", Locale.GERMAN, "<arg:0> Herone · <arg:1>");
        registerMessage("travel.option.free", Locale.ENGLISH, "Free · <arg:0>");
        registerMessage("travel.option.free", Locale.GERMAN, "Kostenlos · <arg:0>");
        registerMessage("travel.click", Locale.ENGLISH, "Click to travel");
        registerMessage("travel.click", Locale.GERMAN, "Klicken zum Reisen");
        registerMessage("travel.channel", Locale.ENGLISH, "<yellow><arg:0></yellow> <gray>in <arg:1> s · stand still");
        registerMessage("travel.channel", Locale.GERMAN, "<yellow><arg:0></yellow> <gray>in <arg:1> s · stillstehen");
        registerMessage("travel.cancelled", Locale.ENGLISH, "<red>Travel cancelled");
        registerMessage("travel.cancelled", Locale.GERMAN, "<red>Reise abgebrochen");
        registerMessage("travel.arrived", Locale.ENGLISH, QuestsXL.EXPLORATION + "<gray>Fast travel to <yellow><arg:0></yellow>: <gold><arg:1> herone");
        registerMessage("travel.arrived", Locale.GERMAN, QuestsXL.EXPLORATION + "<gray>Schnellreise nach <yellow><arg:0></yellow>: <gold><arg:1> Herone");
        registerMessage("travel.arrived.free", Locale.ENGLISH, QuestsXL.EXPLORATION + "<gray>Fast travel to <yellow><arg:0>");
        registerMessage("travel.arrived.free", Locale.GERMAN, QuestsXL.EXPLORATION + "<gray>Schnellreise nach <yellow><arg:0>");
        registerMessage("travel.notEnough", Locale.ENGLISH, "<red>Not enough herone");
        registerMessage("travel.notEnough", Locale.GERMAN, "<red>Nicht genug Herone");
        registerMessage("travel.failed", Locale.ENGLISH, "<red>Travel failed");
        registerMessage("travel.failed", Locale.GERMAN, "<red>Reise fehlgeschlagen");
        registerMessage("travel.refunded", Locale.ENGLISH, "<red>Travel failed, fee refunded");
        registerMessage("travel.refunded", Locale.GERMAN, "<red>Reise fehlgeschlagen, Gebühr erstattet");
        registerMessage("travel.refused.away", Locale.ENGLISH, "<red>Too far from the waypoint");
        registerMessage("travel.refused.away", Locale.GERMAN, "<red>Zu weit vom Wegpunkt entfernt");
        registerMessage("travel.refused.combat", Locale.ENGLISH, "<red>Not in combat mode");
        registerMessage("travel.refused.combat", Locale.GERMAN, "<red>Nicht im Kampfmodus");
        registerMessage("travel.refused.here", Locale.ENGLISH, "<red>Not from here");
        registerMessage("travel.refused.here", Locale.GERMAN, "<red>Von hier aus nicht möglich");
        registerMessage("travel.refused.unknown", Locale.ENGLISH, "<red>Waypoint not unlocked");
        registerMessage("travel.refused.unknown", Locale.GERMAN, "<red>Wegpunkt nicht freigeschaltet");
        registerMessage("travel.refused.cooldown", Locale.ENGLISH, "<red>Not ready yet");
        registerMessage("travel.refused.cooldown", Locale.GERMAN, "<red>Noch nicht bereit");

        // Quest GUI messages
        registerMessage("gui.quest.title", Locale.ENGLISH, "Quests");
        registerMessage("gui.quest.title", Locale.GERMAN, "Quests");
        registerMessage("gui.quest.empty", Locale.ENGLISH, "No active quests");
        registerMessage("gui.quest.empty", Locale.GERMAN, "Keine aktiven Quests");
        registerMessage("gui.quest.click.track", Locale.ENGLISH, "Click to track");
        registerMessage("gui.quest.click.track", Locale.GERMAN, "Klicken zum Tracken");
        registerMessage("gui.quest.click.untrack", Locale.ENGLISH, "Click to untrack");
        registerMessage("gui.quest.click.untrack", Locale.GERMAN, "Klicken zum Entracken");
        registerMessage("gui.quest.objective.more", Locale.ENGLISH, "  …");
        registerMessage("gui.quest.objective.more", Locale.GERMAN, "  …");
        registerMessage("gui.quest.nav.count", Locale.ENGLISH, "<arg:0> active quests");
        registerMessage("gui.quest.nav.count", Locale.GERMAN, "<arg:0> aktive Quests");

        // Daily Quest messages
        registerMessage("daily.disabled", Locale.ENGLISH, "<gray>Daily quests are currently disabled.");
        registerMessage("daily.disabled", Locale.GERMAN, "<gray>Tägliche Quests sind derzeit deaktiviert.");
        registerMessage("daily.none", Locale.ENGLISH, "<gray>No daily quests are currently available.");
        registerMessage("daily.none", Locale.GERMAN, "<gray>Keine täglichen Quests sind derzeit verfügbar.");
        registerMessage("daily.header", Locale.ENGLISH, "<dark_gray><st>               </st> <yellow><bold>Daily Quests</bold> <dark_gray><st>               </st>");
        registerMessage("daily.header", Locale.GERMAN, "<dark_gray><st>               </st> <yellow><bold>Tägliche Quests</bold> <dark_gray><st>               </st>");
        registerMessage("daily.progress", Locale.ENGLISH, "<gray>Progress: <green><arg:0><gray>/<green><arg:1>");
        registerMessage("daily.progress", Locale.GERMAN, "<gray>Fortschritt: <green><arg:0><gray>/<green><arg:1>");
        registerMessage("daily.progress.complete", Locale.ENGLISH, "<gray>Progress: <green><arg:0><gray>/<green><arg:1> <green>✓ Completed!");
        registerMessage("daily.progress.complete", Locale.GERMAN, "<gray>Fortschritt: <green><arg:0><gray>/<green><arg:1> <green>✓ Abgeschlossen!");
        registerMessage("daily.resets", Locale.ENGLISH, "<gray>Resets in: <yellow><arg:0>");
        registerMessage("daily.resets", Locale.GERMAN, "<gray>Erneuert in: <yellow><arg:0>");
        registerMessage("daily.bonus.claimed", Locale.ENGLISH, "<green><bold>✓</bold> <green>All daily quests completed! Bonus rewards claimed!");
        registerMessage("daily.bonus.claimed", Locale.GERMAN, "<green><bold>✓</bold> <green>Alle täglichen Quests abgeschlossen! Bonusbelohnungen erhalten!");

        // Weekly Quest messages
        registerMessage("weekly.disabled", Locale.ENGLISH, "<gray>Weekly quests are currently disabled.");
        registerMessage("weekly.disabled", Locale.GERMAN, "<gray>Wöchentliche Quests sind derzeit deaktiviert.");
        registerMessage("weekly.none", Locale.ENGLISH, "<gray>No weekly quests are currently available.");
        registerMessage("weekly.none", Locale.GERMAN, "<gray>Keine wöchentlichen Quests sind derzeit verfügbar.");
        registerMessage("weekly.header", Locale.ENGLISH, "<dark_gray><st>               </st> <light_purple><bold>Weekly Quests</bold> <dark_gray><st>               </st>");
        registerMessage("weekly.header", Locale.GERMAN, "<dark_gray><st>               </st> <light_purple><bold>Wöchentliche Quests</bold> <dark_gray><st>               </st>");
        registerMessage("weekly.progress", Locale.ENGLISH, "<gray>Progress: <green><arg:0><gray>/<green><arg:1>");
        registerMessage("weekly.progress", Locale.GERMAN, "<gray>Fortschritt: <green><arg:0><gray>/<green><arg:1>");
        registerMessage("weekly.progress.complete", Locale.ENGLISH, "<gray>Progress: <green><arg:0><gray>/<green><arg:1> <green>✓ Completed!");
        registerMessage("weekly.progress.complete", Locale.GERMAN, "<gray>Fortschritt: <green><arg:0><gray>/<green><arg:1> <green>✓ Abgeschlossen!");
        registerMessage("weekly.resets", Locale.ENGLISH, "<gray>Resets in: <yellow><arg:0>");
        registerMessage("weekly.resets", Locale.GERMAN, "<gray>Erneuert in: <yellow><arg:0>");
        registerMessage("weekly.bonus.claimed", Locale.ENGLISH, "<green><bold>✓</bold> <green>All weekly quests completed! Bonus rewards claimed!");
        registerMessage("weekly.bonus.claimed", Locale.GERMAN, "<green><bold>✓</bold> <green>Alle wöchentlichen Quests abgeschlossen! Bonusbelohnungen erhalten!");

        // Periodic Quest reset broadcasts
        registerMessage("daily.reset.broadcast", Locale.ENGLISH, "<yellow><bold>Daily quests have reset!");
        registerMessage("daily.reset.broadcast", Locale.GERMAN, "<yellow><bold>Tägliche Quests wurden erneuert!");
        registerMessage("weekly.reset.broadcast", Locale.ENGLISH, "<yellow><bold>Weekly quests have reset!");
        registerMessage("weekly.reset.broadcast", Locale.GERMAN, "<yellow><bold>Wöchentliche Quests wurden erneuert!");

        // Periodic Quest bonus notifications (sent to individual player)
        registerMessage("daily.bonus.received", Locale.ENGLISH, "<green><bold>You completed all daily quests and received bonus rewards!");
        registerMessage("daily.bonus.received", Locale.GERMAN, "<green><bold>Du hast alle täglichen Quests abgeschlossen und Bonusbelohnungen erhalten!");
        registerMessage("weekly.bonus.received", Locale.ENGLISH, "<green><bold>You completed all weekly quests and received bonus rewards!");
        registerMessage("weekly.bonus.received", Locale.GERMAN, "<green><bold>Du hast alle wöchentlichen Quests abgeschlossen und Bonusbelohnungen erhalten!");

        // Periodic Quest system messages
        registerMessage("periodic.system.disabled", Locale.ENGLISH, QuestsXL.ERROR + "Periodic quest system is not enabled.");
        registerMessage("periodic.system.disabled", Locale.GERMAN, QuestsXL.ERROR + "Das periodische Quest-System ist nicht aktiviert.");

        // Chronicle
        registerMessage("chronicle.title", Locale.ENGLISH, "Chronicle");
        registerMessage("chronicle.title", Locale.GERMAN, "Chronik");
        registerMessage("chronicle.disabled", Locale.ENGLISH, "<gray>The chronicle is currently disabled.");
        registerMessage("chronicle.disabled", Locale.GERMAN, "<gray>Die Chronik ist derzeit deaktiviert.");
        registerMessage("chronicle.balance", Locale.ENGLISH, "<gray>Chronicle marks: <gold><arg:0>");
        registerMessage("chronicle.balance", Locale.GERMAN, "<gray>Chronikmarken: <gold><arg:0>");
        registerMessage("chronicle.rerolls", Locale.ENGLISH, "<gray>Rerolls left: <yellow><arg:0><gray> daily, <yellow><arg:1><gray> weekly (cost: <gold><arg:2><gray> marks)");
        registerMessage("chronicle.rerolls", Locale.GERMAN, "<gray>Neuwürfe übrig: <yellow><arg:0><gray> täglich, <yellow><arg:1><gray> wöchentlich (Kosten: <gold><arg:2><gray> Marken)");
        registerMessage("chronicle.marks.gained", Locale.ENGLISH, "<gold>+<arg:0> chronicle marks <dark_gray>(<gray><arg:1><dark_gray>)");
        registerMessage("chronicle.marks.gained", Locale.GERMAN, "<gold>+<arg:0> Chronikmarken <dark_gray>(<gray><arg:1><dark_gray>)");
        registerMessage("chronicle.button.shop", Locale.ENGLISH, "Weekly offers");
        registerMessage("chronicle.button.shop", Locale.GERMAN, "Angebote der Woche");
        registerMessage("chronicle.button.reroll.daily", Locale.ENGLISH, "Reroll daily: <arg:0>");
        registerMessage("chronicle.button.reroll.daily", Locale.GERMAN, "Täglich neu würfeln: <arg:0>");
        registerMessage("chronicle.button.reroll.weekly", Locale.ENGLISH, "Reroll weekly: <arg:0>");
        registerMessage("chronicle.button.reroll.weekly", Locale.GERMAN, "Wöchentlich neu würfeln: <arg:0>");
        registerMessage("chronicle.button.close", Locale.ENGLISH, "Close");
        registerMessage("chronicle.button.close", Locale.GERMAN, "Schließen");
        registerMessage("chronicle.button.more", Locale.ENGLISH, "More…");
        registerMessage("chronicle.button.more", Locale.GERMAN, "Mehr…");
        registerMessage("chronicle.button.offer", Locale.ENGLISH, "<arg:0> <dark_gray>- <gold><arg:1> marks");
        registerMessage("chronicle.button.offer", Locale.GERMAN, "<arg:0> <dark_gray>- <gold><arg:1> Marken");
        registerMessage("chronicle.shop.title", Locale.ENGLISH, "Chronicle offers");
        registerMessage("chronicle.shop.title", Locale.GERMAN, "Angebote der Chronik");
        registerMessage("chronicle.shop.rotation", Locale.ENGLISH, "<gray>The offers change with the weekly reset.");
        registerMessage("chronicle.shop.rotation", Locale.GERMAN, "<gray>Die Angebote wechseln mit dem wöchentlichen Reset.");
        registerMessage("chronicle.shop.empty", Locale.ENGLISH, "<gray>There are no offers this week.");
        registerMessage("chronicle.shop.empty", Locale.GERMAN, "<gray>Diese Woche gibt es keine Angebote.");
        registerMessage("chronicle.notEnough", Locale.ENGLISH, "<red>You do not have enough chronicle marks.");
        registerMessage("chronicle.notEnough", Locale.GERMAN, "<red>Du hast nicht genug Chronikmarken.");
        registerMessage("chronicle.bought", Locale.ENGLISH, "<green>You received <arg:0><green>.");
        registerMessage("chronicle.bought", Locale.GERMAN, "<green>Du hast <arg:0><green> erhalten.");
        registerMessage("chronicle.wardrobe.title", Locale.ENGLISH, "Looks and titles");
        registerMessage("chronicle.wardrobe.title", Locale.GERMAN, "Aussehen und Titel");
        registerMessage("chronicle.wardrobe.empty", Locale.ENGLISH, "<gray>You own everything there is.");
        registerMessage("chronicle.wardrobe.empty", Locale.GERMAN, "<gray>Du besitzt schon alles.");
        registerMessage("chronicle.wardrobe.owned", Locale.ENGLISH, "<gray>Owned: <white><arg:0>");
        registerMessage("chronicle.wardrobe.owned", Locale.GERMAN, "<gray>Im Besitz: <white><arg:0>");
        registerMessage("chronicle.wardrobe.already", Locale.ENGLISH, "<gray>You already own <arg:0><gray>.");
        registerMessage("chronicle.wardrobe.already", Locale.GERMAN, "<gray>Du besitzt <arg:0><gray> bereits.");
        registerMessage("chronicle.wardrobe.failed", Locale.ENGLISH, "<red><arg:0><red> could not be bought.");
        registerMessage("chronicle.wardrobe.failed", Locale.GERMAN, "<red><arg:0><red> konnte nicht gekauft werden.");
        registerMessage("chronicle.wardrobe.unknown", Locale.ENGLISH, "<red>It is unclear whether <arg:0><red> was bought. Please ask the team.");
        registerMessage("chronicle.wardrobe.unknown", Locale.GERMAN, "<red>Es ist unklar, ob <arg:0><red> gekauft wurde. Bitte frag das Team.");
        registerMessage("chronicle.refund", Locale.ENGLISH, "<gold><arg:0> chronicle marks returned");
        registerMessage("chronicle.refund", Locale.GERMAN, "<gold><arg:0> Chronikmarken zurück");
        registerMessage("chronicle.reroll.success", Locale.ENGLISH, "<green><arg:0><green> was replaced by a new quest.");
        registerMessage("chronicle.reroll.success", Locale.GERMAN, "<green><arg:0><green> wurde durch eine neue Quest ersetzt.");
        registerMessage("chronicle.reroll.notEnough", Locale.ENGLISH, "<red>You do not have enough chronicle marks to reroll.");
        registerMessage("chronicle.reroll.notEnough", Locale.GERMAN, "<red>Du hast nicht genug Chronikmarken zum Neuwürfeln.");
        registerMessage("chronicle.reroll.noCandidates", Locale.ENGLISH, "<red>There is no other quest to replace <arg:0><red> with.");
        registerMessage("chronicle.reroll.noCandidates", Locale.GERMAN, "<red>Es gibt keine andere Quest, die <arg:0><red> ersetzen könnte.");
        registerMessage("chronicle.reroll.failed", Locale.ENGLISH, "<red><arg:0><red> cannot be rerolled right now.");
        registerMessage("chronicle.reroll.failed", Locale.GERMAN, "<red><arg:0><red> kann gerade nicht neu gewürfelt werden.");

        registerMessage("chat.blocked", Locale.ENGLISH, QuestsXL.ERROR + "You cannot use the chat right now.");
        registerMessage("chat.blocked", Locale.GERMAN, QuestsXL.ERROR + "Du kannst den Chat jetzt nicht nutzen.");

        registerMessage("quest.changed", Locale.ENGLISH, "<gray>The quest <green><arg:0><gray> has changed.");
        registerMessage("quest.changed", Locale.GERMAN, "<gray>Die Quest <green><arg:0><gray> wurde geändert.");
        registerMessage("event.left", Locale.ENGLISH, "<gray>Reduced reward for <yellow><arg:0><gray>: <gold><arg:1> Herone<gray>, <aqua><arg:2> XP");
        registerMessage("event.left", Locale.GERMAN, "<gray>Verringerte Belohnung für <yellow><arg:0><gray>: <gold><arg:1> Herone<gray>, <aqua><arg:2> XP");

        registerMessage("quest.command.missing", Locale.ENGLISH, QuestsXL.ERROR + "Please name a quest.");
        registerMessage("quest.command.missing", Locale.GERMAN, QuestsXL.ERROR + "Bitte gib eine Quest an.");
        registerMessage("quest.command.notActive", Locale.ENGLISH, QuestsXL.ERROR + "This quest is not active or does not exist.");
        registerMessage("quest.command.notActive", Locale.GERMAN, QuestsXL.ERROR + "Diese Quest ist nicht aktiv oder existiert nicht.");
        registerMessage("quest.command.tracked", Locale.ENGLISH, "<gray>The quest <green><arg:0> <gray>is now tracked.");
        registerMessage("quest.command.tracked", Locale.GERMAN, "<gray>Die Quest <green><arg:0> <gray>wird nun getrackt.");
        registerMessage("quest.command.noneTracked", Locale.ENGLISH, QuestsXL.ERROR + "You have no tracked quest. Please name a quest.");
        registerMessage("quest.command.noneTracked", Locale.GERMAN, QuestsXL.ERROR + "Du hast keine getrackte Quest. Bitte gib eine Quest an.");

        registerMessage("apartment.notLoaded", Locale.ENGLISH, QuestsXL.ERROR + "Your data is not loaded yet.");
        registerMessage("apartment.notLoaded", Locale.GERMAN, QuestsXL.ERROR + "Deine Daten sind noch nicht geladen.");
        registerMessage("apartment.unknown", Locale.ENGLISH, QuestsXL.ERROR + "This apartment does not exist: <arg:0>");
        registerMessage("apartment.unknown", Locale.GERMAN, QuestsXL.ERROR + "Diese Wohnung gibt es nicht: <arg:0>");
        registerMessage("apartment.notRentable", Locale.ENGLISH, QuestsXL.ERROR + "This apartment cannot be rented right now.");
        registerMessage("apartment.notRentable", Locale.GERMAN, QuestsXL.ERROR + "Diese Wohnung kann gerade nicht gemietet werden.");
        registerMessage("apartment.notAllowed", Locale.ENGLISH, QuestsXL.ERROR + "You cannot rent this right now.");
        registerMessage("apartment.notAllowed", Locale.GERMAN, QuestsXL.ERROR + "Das kannst du gerade nicht mieten.");
        registerMessage("apartment.notEnough", Locale.ENGLISH, QuestsXL.ERROR + "You do not have enough money for the rent.");
        registerMessage("apartment.notEnough", Locale.GERMAN, QuestsXL.ERROR + "Du hast nicht genug Geld für die Miete.");
        registerMessage("apartment.paymentFailed", Locale.ENGLISH, QuestsXL.ERROR + "The payment failed.");
        registerMessage("apartment.paymentFailed", Locale.GERMAN, QuestsXL.ERROR + "Die Zahlung ist fehlgeschlagen.");

        for (Map.Entry<String, Map<Locale, String>> entry : messages.entrySet()) {
            new QTranslatable(entry.getKey(), entry.getValue());
        }
    }

    private void registerMessage(String key, Locale locale, String message) {
        messages.computeIfAbsent(key, s -> new HashMap<>()).putIfAbsent(locale, message);
    }
}
