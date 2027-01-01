package de.erethon.questsxl.livingworld.respawn;

import de.erethon.questsxl.livingworld.EventBudget;
import de.erethon.tyche.TychePlugin;
import de.erethon.tyche.exceptions.InsufficientFundsException;
import de.erethon.tyche.models.OwnerType;
import org.bukkit.Bukkit;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The herone of players who travel between waypoints. A class of its own, so that the listener for the stones
 * also loads without Tyche. Nothing here blocks, the answers come on a thread of Tyche.
 */
final class TravelFees {

    private TravelFees() {
    }

    static boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("Tyche") && TychePlugin.getEconomyService() != null;
    }

    static CompletableFuture<Long> balance(UUID player) {
        return TychePlugin.getEconomyService().getBalance(player, OwnerType.PLAYER, EventBudget.CURRENCY);
    }

    /** Fails if the player has too little, see {@link #isShortOfMoney}, or if the fee could not be booked. */
    static CompletableFuture<Void> take(UUID player, long amount, String reason) {
        return TychePlugin.getEconomyService().withdraw(player, OwnerType.PLAYER, EventBudget.CURRENCY, amount, reason, player)
                .thenAccept(transaction -> {});
    }

    static CompletableFuture<Void> giveBack(UUID player, long amount, String reason) {
        return TychePlugin.getEconomyService().deposit(player, OwnerType.PLAYER, EventBudget.CURRENCY, amount, reason, player)
                .thenAccept(transaction -> {});
    }

    static boolean isShortOfMoney(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof InsufficientFundsException) return true;
        }
        return false;
    }
}
