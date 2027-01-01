package de.erethon.questsxl.gui;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.ChronicleSettings;
import de.erethon.questsxl.quest.MarkOffers;
import de.erethon.questsxl.quest.PendingReward;
import de.erethon.questsxl.quest.PeriodicQuestManager;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Chronicle dialog: shows chronicle marks, lets players reroll unfinished periodic quests and buy this week's offers.
 */
public final class ChronicleDialog {

    private static RheaPrompt prompt;
    /** Accounts that wait for the result of a purchase. */
    private static final Set<UUID> buying = new HashSet<>();

    private ChronicleDialog() {
    }

    public static void open(QPlayer qPlayer) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null) return;
        manager.syncActiveQuests(qPlayer);
        ChronicleSettings settings = manager.getChronicle();
        if (!settings.enabled()) {
            player.sendMessage(Component.translatable("qxl.chronicle.disabled"));
            return;
        }
        List<Component> body = List.of(
                Component.translatable("qxl.chronicle.balance", Component.text(manager.getMarks(qPlayer))),
                Component.translatable("qxl.chronicle.rerolls",
                        Component.text(manager.getRerollsLeft(qPlayer, true)),
                        Component.text(manager.getRerollsLeft(qPlayer, false)),
                        Component.text(settings.rerollCost())));
        List<RheaPrompt.Choice> buttons = new ArrayList<>();
        buttons.add(button(player, Component.translatable("qxl.chronicle.button.shop"), p -> openShop(qPlayer)));
        if (MarkOffers.SELLERS.stream().anyMatch(seller -> !seller.offers(qPlayer).isEmpty())) {
            buttons.add(button(player, Component.translatable("qxl.chronicle.wardrobe.title"), p -> openWardrobe(qPlayer)));
        }
        for (QQuest quest : manager.getRerollable(qPlayer, true)) {
            buttons.add(button(player, Component.translatable("qxl.chronicle.button.reroll.daily", questName(quest)),
                    p -> reroll(qPlayer, quest, true)));
        }
        for (QQuest quest : manager.getRerollable(qPlayer, false)) {
            buttons.add(button(player, Component.translatable("qxl.chronicle.button.reroll.weekly", questName(quest)),
                    p -> reroll(qPlayer, quest, false)));
        }
        show(player, Component.translatable("qxl.chronicle.title"), body, buttons, p -> open(qPlayer));
    }

    public static void openShop(QPlayer qPlayer) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null) return;
        ChronicleSettings settings = manager.getChronicle();
        List<ChronicleSettings.Offer> offers = settings.offersForWeek(weekIndex(manager));
        List<Component> body = new ArrayList<>();
        body.add(Component.translatable("qxl.chronicle.balance", Component.text(manager.getMarks(qPlayer))));
        body.add(Component.translatable(offers.isEmpty() ? "qxl.chronicle.shop.empty" : "qxl.chronicle.shop.rotation"));
        List<RheaPrompt.Choice> buttons = new ArrayList<>();
        for (ChronicleSettings.Offer offer : offers) {
            buttons.add(button(player, Component.translatable("qxl.chronicle.button.offer", offer.name().get(),
                    Component.text(offer.price())), p -> buy(qPlayer, offer)));
        }
        show(player, Component.translatable("qxl.chronicle.shop.title"), body, buttons, p -> openShop(qPlayer));
    }

    /** What is always for sale. */
    private static void openWardrobe(QPlayer qPlayer) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null || qPlayer.isClosed()) return;
        List<Component> body = new ArrayList<>();
        body.add(Component.translatable("qxl.chronicle.balance", Component.text(manager.getMarks(qPlayer))));
        List<RheaPrompt.Choice> buttons = new ArrayList<>();
        List<Component> owned = new ArrayList<>();
        for (MarkOffers seller : MarkOffers.SELLERS) {
            for (MarkOffers.Offer offer : seller.offers(qPlayer)) {
                if (offer.owned()) {
                    owned.add(localize(player, offer.name()));
                    continue;
                }
                buttons.add(button(player, Component.translatable("qxl.chronicle.button.offer", offer.name(), Component.text(offer.marks())),
                        p -> buy(qPlayer, seller, offer)));
            }
        }
        if (buttons.isEmpty()) body.add(Component.translatable("qxl.chronicle.wardrobe.empty"));
        if (!owned.isEmpty()) body.add(Component.translatable("qxl.chronicle.wardrobe.owned", Component.join(JoinConfiguration.commas(true), owned)));
        show(player, Component.translatable("qxl.chronicle.wardrobe.title"), body, buttons, p -> openWardrobe(qPlayer));
    }

    private static void buy(QPlayer qPlayer, MarkOffers seller, MarkOffers.Offer offer) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null || qPlayer.isClosed()) return;
        // The price may have changed since the window opened, or the player has bought it in another one
        if (buying.contains(qPlayer.getUUID()) || !seller.offers(qPlayer).contains(offer)) {
            openWardrobe(qPlayer);
            return;
        }
        if (manager.getMarks(qPlayer) < offer.marks()) {
            player.sendMessage(Component.translatable("qxl.chronicle.notEnough"));
            openWardrobe(qPlayer);
            return;
        }
        buying.add(qPlayer.getUUID());
        String score = manager.getChronicle().markScore();
        qPlayer.removeScore(score, offer.marks());
        try {
            seller.grant(qPlayer, offer, result -> bought(qPlayer, offer, score, result));
        } catch (RuntimeException exception) {
            QuestsXL.get().addRuntimeError(new FriendlyError("Chronicle", "Failed to sell " + offer.id(), exception, "Player: " + qPlayer.getName()));
            bought(qPlayer, offer, score, MarkOffers.Result.FAILED);
        }
    }

    private static void bought(QPlayer qPlayer, MarkOffers.Offer offer, String score, MarkOffers.Result result) {
        if (!buying.remove(qPlayer.getUUID())) return;
        // Noted in the database, because the player may have left or changed the character
        if (result == MarkOffers.Result.OWNED || result == MarkOffers.Result.FAILED) {
            QuestsXL.get().getPendingRewards().add(PendingReward.of(qPlayer.getCharacterId(), PendingReward.Kind.MARKS, score, String.valueOf(offer.marks()), null));
        }
        Player player = qPlayer.getPlayer();
        if (qPlayer.isClosed() || !player.isOnline() || !QuestsXL.get().isEnabled()) return;
        player.sendMessage(Component.translatable(switch (result) {
            case SOLD -> "qxl.chronicle.bought";
            case OWNED -> "qxl.chronicle.wardrobe.already";
            case FAILED -> "qxl.chronicle.wardrobe.failed";
            case UNKNOWN -> "qxl.chronicle.wardrobe.unknown";
        }, localize(player, offer.name())));
        openWardrobe(qPlayer);
    }

    private static void buy(QPlayer qPlayer, ChronicleSettings.Offer offer) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null || qPlayer.isClosed()) return;
        // Re-check the rotation, the dialog may have been open across the weekly reset.
        if (!manager.getChronicle().offersForWeek(weekIndex(manager)).contains(offer)) {
            openShop(qPlayer);
            return;
        }
        if (manager.getMarks(qPlayer) < offer.price()) {
            player.sendMessage(Component.translatable("qxl.chronicle.notEnough"));
            openShop(qPlayer);
            return;
        }
        qPlayer.removeScore(manager.getChronicle().markScore(), offer.price());
        for (QAction action : offer.actions()) {
            try {
                action.play(qPlayer);
            } catch (Exception e) {
                QuestsXL.get().getErrors().add(new FriendlyError("Chronicle", "Failed to give chronicle offer " + offer.id(),
                        e.getMessage(), "Player: " + qPlayer.getName()));
            }
        }
        player.sendMessage(Component.translatable("qxl.chronicle.bought", offer.name().get()));
        openShop(qPlayer);
    }

    private static void reroll(QPlayer qPlayer, QQuest quest, boolean daily) {
        PeriodicQuestManager manager = QuestsXL.get().getPeriodicQuestManager();
        Player player = qPlayer.getPlayer();
        if (manager == null || player == null || qPlayer.isClosed()) return;
        PeriodicQuestManager.RerollResult result = manager.reroll(qPlayer, quest, daily);
        player.sendMessage(Component.translatable("qxl.chronicle.reroll." + switch (result) {
            case SUCCESS -> "success";
            case NOT_ENOUGH_MARKS -> "notEnough";
            case NO_CANDIDATES -> "noCandidates";
            default -> "failed";
        }, questName(quest)));
        open(qPlayer);
    }

    private static long weekIndex(PeriodicQuestManager manager) {
        return manager.getNextWeeklyReset().toLocalDate().toEpochDay() / 7;
    }

    static Component questName(QQuest quest) {
        return quest.displayName() != null ? quest.displayName().get() : Component.text(quest.getName());
    }

    private static RheaPrompt.Choice button(Player player, Component label, Consumer<Player> onClick) {
        Component text = localize(player, label);
        return new RheaPrompt.Choice(printable(text), text, onClick, false);
    }

    static void show(Player player, Component title, List<Component> body, List<RheaPrompt.Choice> buttons, Consumer<Player> reopen) {
        if (prompt == null) prompt = new RheaPrompt(QuestsXL.get(), new Rhea(QuestsXL.get()), "rhea/templates");
        RheaPrompt.Labels labels = new RheaPrompt.Labels(
                localize(player, title),
                localize(player, Component.translatable("qxl.chronicle.button.close")),
                printable(localize(player, Component.translatable("qxl.chronicle.button.more"))));
        prompt.show(player, labels, printable(localize(player, title)),
                body.stream().map(component -> printable(localize(player, component))).toList(), buttons, reopen);
    }

    /** Painted windows measure their text, so anything the client would resolve itself becomes plain text. */
    static Component printable(Component component) {
        Component own = component instanceof TextComponent ? component.children(List.of())
                : Component.text(PlainTextComponentSerializer.plainText().serialize(component.children(List.of()))).style(component.style());
        return own.children(component.children().stream().map(ChronicleDialog::printable).toList());
    }

    static Component localize(Player player, Component component) {
        Component localized = GlobalTranslator.render(component, player.locale());
        if (!(component instanceof TranslatableComponent translatable) || translatable.arguments().isEmpty()) {
            return localized;
        }
        for (int i = 0; i < translatable.arguments().size(); i++) {
            Object value = translatable.arguments().get(i).value();
            Component arg = value instanceof Component argument ? localize(player, argument) : Component.text(String.valueOf(value));
            localized = localized.replaceText(TextReplacementConfig.builder()
                    .matchLiteral("<arg:" + i + ">").replacement(arg).build());
        }
        return localized;
    }
}
