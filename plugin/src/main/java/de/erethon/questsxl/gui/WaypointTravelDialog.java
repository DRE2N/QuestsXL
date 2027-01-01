package de.erethon.questsxl.gui;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.ExplorationSet;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import de.erethon.questsxl.livingworld.respawn.WaypointTravel;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * The waypoints a player can travel to from the one they stand at, nearest first. The fee comes first on a button,
 * as long names are cut off at the end. Pointing at one shows its area and how far it is.
 */
public final class WaypointTravelDialog {

    private static final TextColor MUTED = TextColor.color(0xC3C9C8);

    private WaypointTravelDialog() {
    }

    public static void open(Player player, WaypointTravel travel, RespawnPoint origin, long balance, List<WaypointTravel.Destination> destinations) {
        List<Component> body = new ArrayList<>();
        body.add(Component.translatable("qxl.travel.origin", origin.displayName().get()));
        body.add(Component.translatable("qxl.travel.balance", amount(player, balance)));
        if (destinations.isEmpty()) body.add(Component.translatable("qxl.travel.empty"));
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        for (WaypointTravel.Destination destination : destinations) {
            RespawnPoint point = destination.point();
            Component name = point.displayName().get();
            Component label = text(player, destination.fee() > 0
                    ? Component.translatable("qxl.travel.option", amount(player, destination.fee()), name)
                    : Component.translatable("qxl.travel.option.free", name));
            choices.add(new RheaPrompt.Choice(label, tooltip(player, destination),
                    destination.refusal() != null ? null : clicked -> travel.start(clicked, origin, point), true));
        }
        ChronicleDialog.show(player, Component.translatable("qxl.travel.title"), body, choices, clicked -> travel.open(clicked, origin));
    }

    /** A number of herone the way the player writes numbers. */
    public static Component amount(Player player, long herone) {
        return Component.text(String.format(player.locale(), "%,d", herone));
    }

    private static Component tooltip(Player player, WaypointTravel.Destination destination) {
        RespawnPoint point = destination.point();
        List<Component> lines = new ArrayList<>();
        lines.add(text(player, point.displayName().get()));
        Component distance = text(player, Component.translatable("qxl.explorer.distance", Component.text(destination.distance())));
        ExplorationSet area = QuestsXL.get().getExploration().getSetContaining(point);
        lines.add((area == null ? distance
                : Component.empty().append(text(player, area.displayName().get())).append(Component.text(", ")).append(distance)).color(MUTED));
        lines.add(destination.refusal() != null ? text(player, destination.refusal()).color(NamedTextColor.RED)
                : text(player, Component.translatable("qxl.travel.click")).color(NamedTextColor.GOLD));
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private static Component text(Player player, Component component) {
        return ChronicleDialog.printable(ChronicleDialog.localize(player, component));
    }
}
