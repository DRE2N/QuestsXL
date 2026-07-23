package de.erethon.questsxl.runtime;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import java.util.concurrent.CompletableFuture;

public final class MainThreadExecutor {
    private MainThreadExecutor() {
    }

    public static void execute(Runnable action) {
        if (Bukkit.isPrimaryThread()) {
            action.run();
        } else {
            Bukkit.getScheduler().runTask(QuestsXL.get(), action);
        }
    }

    public static CompletableFuture<Void> submit(Runnable action) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        execute(() -> {
            try {
                action.run();
                result.complete(null);
            } catch (Throwable throwable) {
                result.completeExceptionally(throwable);
            }
        });
        return result;
    }
}
