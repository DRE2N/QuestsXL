package de.erethon.questsxl.animation;

import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QCutsceneTest {

    private final World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
            new Class<?>[]{World.class}, (proxy, method, args) -> {
                if (method.getName().equals("getName")) return "test";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return null;
            });

    @Test
    void samplesTimedPathAndShortestYawArc() {
        QCutscene scene = new QCutscene("test");
        scene.addKeyframe(0, new Location(world, 0, 0, 0, 179, 0));
        scene.addKeyframe(20, new Location(world, 10, 0, 0, -179, 20));
        scene.addKeyframe(60, new Location(world, 20, 10, 0, -170, 40));

        assertEquals(0, scene.sample(-1).getX());
        assertEquals(5, scene.sample(10).getX());
        assertEquals(0, scene.sample(10).getY());
        assertEquals(10, scene.sample(20).getX());
        assertEquals(15, scene.sample(40).getX());
        assertEquals(5, scene.sample(40).getY());
        assertEquals(20, scene.sample(100).getX());
        assertEquals(180, scene.sample(10).getYaw(), 2);
        assertEquals(10, scene.sample(10).getPitch(), 3);
        assertEquals(60, scene.duration());
    }

    @Test
    void rejectsInvalidTimelineAndRebasesAfterRemovingStart() {
        QCutscene scene = new QCutscene("test");
        assertThrows(IllegalArgumentException.class,
                () -> scene.addKeyframe(5, new Location(world, 0, 0, 0)));
        scene.addKeyframe(0, new Location(world, 0, 0, 0));
        scene.addKeyframe(20, new Location(world, 10, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> scene.addKeyframe(20, new Location(world, 20, 0, 0)));
        scene.removeKeyframe(0);
        assertEquals(0, scene.duration());
        assertEquals(0, scene.getKeyframes().getFirst().tick());
    }

    @Test
    void subtitlesHaveBoundedNonOverlappingDurations() {
        QCutscene scene = new QCutscene("test");
        scene.addKeyframe(0, new Location(world, 0, 0, 0));
        scene.addKeyframe(60, new Location(world, 10, 0, 0));
        scene.addSubtitle(10, 20, "<white>First");
        scene.addSubtitle(30, 20, "<white>Second");

        assertEquals(null, scene.subtitleAt(9));
        assertEquals("<white>First", scene.subtitleAt(10).text());
        assertEquals("<white>Second", scene.subtitleAt(30).text());
        assertEquals(null, scene.subtitleAt(50));
        assertThrows(IllegalArgumentException.class, () -> scene.addSubtitle(25, 10, "Overlap"));
        assertThrows(IllegalArgumentException.class, () -> scene.addSubtitle(55, 10, "Too late"));
        assertThrows(IllegalStateException.class, () -> scene.removeKeyframe(1));
    }
}
