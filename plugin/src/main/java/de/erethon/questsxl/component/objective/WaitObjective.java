package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import de.erethon.questsxl.runtime.RuntimeStateCodec;
import de.erethon.questsxl.runtime.RuntimeStateSpec;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

@QLoadableDoc(
        value = "wait",
        description = "This objective is completed after a certain amount of time has passed, or after a player has been in a certain location for a certain amount of time.",
        shortExample = "wait: duration=100",
        longExample = {
                "wait:",
                "  duration: 10",
                "  x: 100",
                "  y: 100",
                "  z: 100",
                "  range: 5"
        }
)
public class WaitObjective extends QBaseObjective {

    @QParamDoc(name = "duration", description = "The time in seconds that the objective holder has to wait.", required = true)
    long duration;
    // optional
    @QParamDoc(name = "location", description = "The location that the objective holder must be in to complete the objective.")
    QLocation location;
    @QParamDoc(name = "range", description = "How close the objective holder has to get to the location", def = "1")
    int distance;
    private static final RuntimeStateSpec<WaitState> STATE = RuntimeStateSpec.persisted(
            "wait",
            ignored -> new WaitState(),
            new RuntimeStateCodec<>() {
                @Override
                public JsonElement encode(WaitState state) {
                    return new JsonPrimitive(state.secondsWaited);
                }

                @Override
                public WaitState decode(JsonElement value) {
                    WaitState state = new WaitState();
                    state.secondsWaited = value.getAsInt();
                    return state;
                }
            }
    );

    @Override
    public java.util.Optional<RuntimeStateSpec<WaitState>> runtimeStateSpec() {
        return java.util.Optional.of(STATE);
    }

    @Override
    public void onStart(ActiveObjective active) {
        schedule(active);
    }

    @Override
    public void onResume(ActiveObjective active) {
        schedule(active);
    }

    private void schedule(ActiveObjective active) {
        var holder = active.getHolder();
        WaitState state = active.state(STATE);
        if (location == null) {
            long remaining = Math.max(0, duration - state.secondsWaited);
            active.getRuntimeScope().later(() -> complete(holder, this, holder), remaining * 20L);
        } else {
            active.getRuntimeScope().repeating(() -> {
                var holderLocation = holder.getLocation();
                var target = holderLocation == null ? null : location.get(holderLocation);
                if (holderLocation != null && target != null && holderLocation.getWorld() == target.getWorld()
                        && holderLocation.distance(target) <= distance) {
                    if (++state.secondsWaited >= duration) {
                        complete(holder, this, holder);
                    }
                } else {
                    state.secondsWaited = 0;
                }
            }, 20L, 20L);
        }
    }

    @Override
    public void check(ActiveObjective active, Event event) {

    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        duration = cfg.getLong("duration");
        if (duration < 0) {
            throw new RuntimeException("The wait objective in " + cfg.getName() + " contains a negative duration.");
        }
        location = cfg.getQLocation("location", null);
        distance = cfg.getInt("range", 1);
        if (distance <= 0) {
            throw new RuntimeException("The wait objective in " + cfg.getName() + " contains a negative range.");
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Wait; de=Warte");
    }

    @Override
    public Class<?> getEventType() {
        return null;
    }

    private static final class WaitState {
        private int secondsWaited;
    }
}
