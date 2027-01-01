package de.erethon.questsxl.quest;

import de.erethon.hephaestus.Hephaestus;
import de.erethon.hephaestus.cosmetics.CosmeticWardrobe;
import de.erethon.hephaestus.menu.PendingTrades;
import de.erethon.hephaestus.utils.UnknownOutcomeException;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

/** The looks and titles of the wardrobe. They belong to the account, not to the character. */
public final class WardrobeOffers implements MarkOffers {

    private static final String SOURCE = "chronicle:marks";

    @Override
    public List<Offer> offers(QPlayer player) {
        CosmeticWardrobe wardrobe = Hephaestus.INSTANCE.getCosmeticWardrobe();
        if (wardrobe == null) return List.of();
        try {
            return wardrobe.offers(player.getUUID()).stream().filter(offer -> offer.marks() > 0)
                    .map(offer -> new Offer(offer.id(), offer.name(), offer.marks(), offer.owned())).toList();
        } catch (IOException notLoaded) {
            return List.of();
        }
    }

    @Override
    public void grant(QPlayer player, Offer offer, Consumer<Result> result) {
        CosmeticWardrobe wardrobe = Hephaestus.INSTANCE.getCosmeticWardrobe();
        if (wardrobe == null || Hephaestus.INSTANCE.getPendingTrades() == null) {
            result.accept(Result.FAILED);
            return;
        }
        UUID account = player.getUUID();
        String what = player.getName() + " (" + account + ") buys " + offer.id() + " in the chronicle for " + offer.marks() + " marks";
        Hephaestus.INSTANCE.getPendingTrades().add(() -> what, wardrobe.unlock(account, offer.id(), SOURCE), (isNew, error) -> {
            if (error == null) {
                result.accept(isNew ? Result.SOLD : Result.OWNED);
                return;
            }
            boolean unknown = UnknownOutcomeException.is(error);
            QuestsXL.get().getLogger().log(Level.SEVERE, (unknown ? "This may or may not have happened, so no marks were given back. " : "Failed: ") + what, error);
            result.accept(unknown ? Result.UNKNOWN : Result.FAILED);
        });
    }

    /** Marks can only go back while the database is still there, so this cannot wait for Hephaestus to stop. */
    public void finish() {
        PendingTrades trades = Hephaestus.INSTANCE == null ? null : Hephaestus.INSTANCE.getPendingTrades();
        if (trades != null) trades.finish(5, TimeUnit.SECONDS);
    }
}
