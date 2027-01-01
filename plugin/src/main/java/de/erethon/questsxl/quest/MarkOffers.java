package de.erethon.questsxl.quest;

import de.erethon.questsxl.player.QPlayer;
import net.kyori.adventure.text.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Sells something in the chronicle for marks that never changes, unlike the offers of the week. Any plugin can
 * {@link #register} one. The chronicle takes the marks before it asks for the goods, and gives them back if there are none.
 */
public interface MarkOffers {

    /**
     * @param id    unique among the offers of this seller
     * @param name  translatable, or in the language of the player
     * @param marks price, at least 1
     * @param owned then it is shown, but not sold
     */
    record Offer(String id, Component name, int marks, boolean owned) {
    }

    enum Result {
        SOLD,
        /** The player has it already. The marks go back. */
        OWNED,
        /** Nothing was sold. The marks go back. */
        FAILED,
        /** Nobody knows whether it was sold. The marks are gone, as the player may have it. */
        UNKNOWN
    }

    /** What to offer to this player, or nothing while it is not known. On the main thread. */
    List<Offer> offers(QPlayer player);

    /**
     * Hands over what the player has paid for. On the main thread.
     *
     * @param result called exactly once on the main thread, also if the player has left or the server is stopping
     */
    void grant(QPlayer player, Offer offer, Consumer<Result> result);

    List<MarkOffers> SELLERS = new CopyOnWriteArrayList<>();

    static void register(MarkOffers seller) {
        if (!SELLERS.contains(seller)) SELLERS.add(seller);
    }

    static void unregister(MarkOffers seller) {
        SELLERS.remove(seller);
    }
}
