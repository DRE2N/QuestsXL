package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.scoreboard.SidebarFont;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A dialogue that a player is in: what is said, which answers there are and when it goes on. How it looks is up to a
 * {@link DialogueView}.
 *
 * <p>A click shows the next line, and without one it follows after a while. Only answers wait for the player. Without an
 * NPC nearby, the player keeps control until there is something to answer.
 *
 * @author Fyreum
 */
public class ActiveDialogue extends BukkitRunnable {

    private static final double MAX_NPC_DISTANCE_SQUARED = 8.0 * 8.0;
    private static final int LEAVE_TICKS = 12;
    /** How long someone who was hurt can fight before the dialogue comes back. */
    private static final int HURT_TICKS = 100;
    /** Time to notice a line. Reading it takes DialogueView.TICKS_PER_LETTER for each letter. */
    private static final int NOTICE_TICKS = 40;
    /** An NPC lets the player finish a thought. */
    private static final int PATIENCE_TICKS = 40;

    private enum Phase { TALKING, ASKING, ENDING, OVER }

    private final QPlayer qPlayer;
    private final Player player;
    private final QDialogue dialogue;
    /** Who the player clicked on. Walking away from them ends the dialogue. */
    private final @Nullable UUID npcEntityId;
    /** Who talks, also if a quest started the dialogue. */
    private final @Nullable UUID speakerId;
    private final @Nullable Runnable onFinish;
    private final Set<Integer> visitedStages = new HashSet<>();

    private Phase phase = Phase.TALKING;
    private @Nullable QActiveDialogueStage stage;
    private int stageIndex;
    private int line;
    private int lineTicks;
    private int lineDelay;
    private int selected;

    private DialogueView view;
    private @Nullable DialogueInput input;
    private @Nullable DialogueFocus focus;
    private @Nullable DialogueGaze gaze;
    private boolean interrupted;
    private double health;
    private int hurtTicks;
    private int sneakTicks;
    /** Someone who already sneaks does not want to leave. */
    private boolean sneakReleased;

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue) {
        this(qPlayer, dialogue, null, null);
    }

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue, Runnable onFinish) {
        this(qPlayer, dialogue, onFinish, null);
    }

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue, Runnable onFinish, UUID npcEntityId) {
        this(qPlayer, dialogue, onFinish, npcEntityId, npcEntityId);
    }

    ActiveDialogue(QPlayer qPlayer, QDialogue dialogue, @Nullable Runnable onFinish, @Nullable UUID npcEntityId, @Nullable UUID speakerId) {
        this.qPlayer = qPlayer;
        this.player = qPlayer.getPlayer();
        this.dialogue = dialogue;
        this.onFinish = onFinish;
        this.npcEntityId = npcEntityId;
        this.speakerId = speakerId;
    }

    public void start() {
        ActiveDialogue previous = qPlayer.getActiveDialogue();
        if (previous != null) previous.finish();
        qPlayer.setActiveDialogue(this);
        qPlayer.clearDialogueRecollection();
        health = player.getHealth();
        if (SidebarFont.available(player)) {
            input = new DialogueInput(player);
            input.connect();
            view = new DialoguePanel(player, input::sendActionBar, isLeavable());
            focus = DialogueFocus.of(player);
        } else {
            view = new DialogueForm(player, this, isLeavable());
        }
        if (speakerId != null) gaze = new DialogueGaze(player, speakerId);
        runTaskTimer(QuestsXL.get(), 1, 1);
        updateInput();
        enter(0);
    }

    /** A quest that waits for the end of the dialogue would be stuck if the player left it. */
    private boolean isLeavable() {
        return onFinish == null;
    }

    public boolean isActive() {
        return phase != Phase.OVER;
    }

    /** Whether the dialogue ended before its end. */
    boolean isInterrupted() {
        return interrupted;
    }

    @Override
    public void run() {
        if (!player.isOnline() || QuestsXL.get().getDatabaseManager().getCurrentPlayer(player) != qPlayer
                || npcEntityId != null && !isNear(npcEntityId)) {
            cancel();
            return;
        }
        if (player.isDead()) {
            if (isLeavable()) {
                cancel();
                return;
            }
            view.setHidden(true);
            hurtTicks = HURT_TICKS;
            health = 0;
            updateInput();
            return;
        }
        // Harm without an attacker, such as fire or poison, has no damage event
        double before = health;
        health = player.getHealth();
        if (health < before && !isTimed()) {
            if (isLeavable()) {
                cancel();
                return;
            }
            hurtTicks = HURT_TICKS;
            view.setHidden(true);
        }
        if (hurtTicks > 0) {
            updateInput();
            if (--hurtTicks > 0) return;
            view.setHidden(false);
        }
        updateInput();
        if (gaze != null) gaze.tick();
        if (focus != null) focus.tick();
        if (wantsToLeave()) {
            cancel();
            return;
        }
        if (input != null) {
            input.tick();
            for (DialogueInput.Action action = input.poll(); action != null && isActive(); action = input.poll()) act(action);
        }
        if (!isActive()) return;
        view.tick(isTimed());
        if (phase == Phase.TALKING) talk();
    }

    /** Nobody stands there and talks, so nobody waits for the player. */
    private boolean isTimed() {
        return phase != Phase.ASKING && phase != Phase.ENDING && (speakerId == null || !isNear(speakerId));
    }

    private void updateInput() {
        if (input == null) return;
        boolean capture = hurtTicks == 0 && !isTimed() && !QuestsXL.get().getAnimationManager().isPlaying(player);
        input.setExclusive(hurtTicks == 0);
        input.setCapturing(capture);
        if (focus != null) focus.setShown(capture);
    }

    private boolean wantsToLeave() {
        if (input == null || !isLeavable()) return false;
        if (!input.isSneaking()) {
            sneakReleased = true;
            sneakTicks = 0;
            return false;
        }
        return sneakReleased && input.isCapturing() && ++sneakTicks >= LEAVE_TICKS;
    }

    private void act(DialogueInput.Action action) {
        switch (action.kind()) {
            case CLICK -> continueDialogue();
            case SCROLL -> changeSelectedOption(action.value());
            case KEY -> {
                if (phase == Phase.ASKING && action.value() < Math.min(DialogueInput.KEYS, options().size())) choose(action.value());
            }
        }
    }

    private void talk() {
        lineTicks++;
        if (view.collects()) {
            next();
            return;
        }
        // The answers belong to the last line and do not need another click
        if (!isTimed() && isLastLine() && !options().isEmpty() && view.isSaid()) endStage();
        else if (lineTicks >= lineDelay && view.isSaid()) next();
    }

    /** The player clicked: shows the rest of the line, goes on, or gives the selected answer. */
    public void continueDialogue() {
        if (!isActive() || view.skip()) return;
        switch (phase) {
            case TALKING -> next();
            case ASKING -> choose(selected);
            default -> finish();
        }
    }

    public boolean changeSelectedOption(int direction) {
        if (phase != Phase.ASKING || options().size() < 2 || direction == 0) return false;
        selected = Math.floorMod(selected + direction, options().size());
        view.ask(selected);
        return true;
    }

    void choose(int index) {
        if (phase != Phase.ASKING || index >= options().size()) return;
        DialogueOption option = options().get(index);
        qPlayer.addDialogueRecollection(player.getName(), plain(option.getText()));
        option.execute(player);
    }

    private List<DialogueOption> options() {
        return stage == null || stage.autoNext ? List.of() : stage.dialogueOptions;
    }

    private boolean isLastLine() {
        return stage != null && line >= stage.messages.size() - 1;
    }

    private void enter(int index) {
        QDialogueStage template = dialogue.getStages().get(index);
        if (template == null) {
            end();
            return;
        }
        QActiveDialogueStage entered = template.start(qPlayer);
        if (!entered.canStart(qPlayer)) {
            cancel();
            return;
        }
        stageIndex = index;
        stage = entered;
        phase = Phase.TALKING;
        view.begin(render(dialogue.getSenderName()), stage.messages.stream().map(message -> render(message.getKey())).toList(),
                options().stream().map(option -> new DialogueView.Answer(render(option.getText()),
                        option.getHint() == null ? null : render(option.getHint()))).toList());
        // Items from the stage before took the place of the lent ones
        if (input != null) input.lendItems();
        // Who comes back to a stage only gets its last line again
        say(visitedStages.add(index) ? 0 : stage.messages.size() - 1);
    }

    private void say(int index) {
        line = index;
        lineTicks = 0;
        var message = stage.messages.get(index);
        String text = plain(message.getKey());
        int reading = NOTICE_TICKS + (int) (text.length() * DialogueView.TICKS_PER_LETTER);
        lineDelay = !isTimed() ? Math.max(message.getValue(), reading) + PATIENCE_TICKS
                : message.getValue() > 0 ? message.getValue() : reading;
        qPlayer.addDialogueRecollection(plain(dialogue.getSenderName()), text);
        view.say(index, isTimed(), qPlayer.hasReadDialogueLine(text));
    }

    private void next() {
        qPlayer.markDialogueLineRead(plain(stage.messages.get(line).getKey()));
        if (isLastLine()) endStage();
        else say(line + 1);
    }

    private void endStage() {
        QActiveDialogueStage ended = stage;
        qPlayer.markDialogueLineRead(plain(ended.messages.get(line).getKey()));
        if (!options().isEmpty()) {
            phase = Phase.ASKING;
            selected = ended.getDefaultIndex();
            updateInput();
            view.ask(selected);
        }
        ended.playActions();
        // The actions can start another dialogue
        if (!isActive() || stage != ended || phase == Phase.ASKING) return;
        if (ended.autoNext) enter(stageIndex + 1);
        else end();
    }

    private void end() {
        if (view.end()) phase = Phase.ENDING;
        else finish();
    }

    public void transitionToStage(int index) {
        if (isActive()) enter(index);
    }

    @Override
    public void cancel() {
        interrupted = true;
        close();
    }

    public void finish() {
        if (!isActive()) return;
        close();
        if (onFinish != null) onFinish.run();
    }

    private void close() {
        if (!isActive()) return;
        phase = Phase.OVER;
        super.cancel();
        if (qPlayer.getActiveDialogue() == this) qPlayer.setActiveDialogue(null);
        if (gaze != null) gaze.release();
        if (!player.isOnline()) return;
        view.close();
        if (focus != null) focus.remove();
        if (input != null) input.disconnect();
        qPlayer.sendDialogueRecollection(plain(dialogue.getSenderName()));
    }

    private Component render(QTranslatable text) {
        return ExecutionContext.resolveText(qPlayer, GlobalTranslator.render(text.get(), player.locale()));
    }

    private String plain(QTranslatable text) {
        return PlainTextComponentSerializer.plainText().serialize(render(text));
    }

    public boolean wasStartedByNpc(UUID entityId) {
        return speakerId != null && speakerId.equals(entityId);
    }

    public QDialogue getDialogue() {
        return dialogue;
    }

    private boolean isNear(@NotNull UUID entityId) {
        Entity npc = QuestsXL.get().getServer().getEntity(entityId);
        if (npc == null || !npc.isValid()) return false;
        Location location = player.getLocation();
        return location.getWorld() == npc.getWorld() && location.distanceSquared(npc.getLocation()) <= MAX_NPC_DISTANCE_SQUARED;
    }
}
