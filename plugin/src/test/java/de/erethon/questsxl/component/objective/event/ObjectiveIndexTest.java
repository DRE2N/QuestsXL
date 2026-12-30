package de.erethon.questsxl.component.objective.event;

import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObjectiveIndexTest {

    private final UUID anna = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();
    private final ActiveObjective ofAnna = objective("anna");
    private final ActiveObjective ofBen = objective("ben");
    private final ActiveObjective ofEvent = objective("event");
    private final ObjectiveIndex index = new ObjectiveIndex();

    ObjectiveIndexTest() {
        index.add(anna, ofAnna);
        index.add(ben, ofBen);
        index.add(null, ofEvent);
    }

    @Test
    void eventsReachTheirPlayersAndSharedObjectives() {
        assertEquals(List.of(ofEvent, ofAnna), visited(List.of(anna)));
        assertEquals(List.of(ofEvent, ofAnna, ofBen), visited(List.of(anna, ben)));
        assertEquals(List.of(ofEvent), visited(List.of(UUID.randomUUID())));
        assertEquals(List.of(ofEvent), visited(List.of()));
    }

    @Test
    void unknownParticipantsReachEveryone() {
        List<ActiveObjective> visited = visited(null);
        assertEquals(3, visited.size());
        assertTrue(visited.containsAll(List.of(ofAnna, ofBen, ofEvent)));
    }

    @Test
    void isEmptyAfterTheLastObjectiveIsGone() {
        index.remove(anna, ofAnna);
        index.remove(null, ofEvent);
        assertFalse(index.isEmpty());
        index.remove(ben, ofBen);
        assertTrue(index.isEmpty());
        index.remove(ben, ofBen);
        assertTrue(index.isEmpty());
    }

    @Test
    void objectivesCanBeRemovedAndAddedWhileVisiting() {
        ActiveObjective next = objective("anna");
        List<ActiveObjective> visited = new ArrayList<>();
        index.forEach(List.of(anna), objective -> {
            visited.add(objective);
            if (objective == ofAnna) {
                index.remove(anna, ofAnna);
                index.add(anna, next);
            }
        });
        assertEquals(List.of(ofEvent, ofAnna), visited);
        assertEquals(List.of(ofEvent, next), visited(List.of(anna)));
    }

    private List<ActiveObjective> visited(List<UUID> players) {
        List<ActiveObjective> result = new ArrayList<>();
        index.forEach(players, result::add);
        return result;
    }

    private static ActiveObjective objective(String holder) {
        return ActiveObjective.restoring(stub(ObjectiveHolder.class, holder), null, null, stub(QObjective.class, holder));
    }

    /** Answers getUniqueId with the name, and is only equal to itself. */
    private static <T> T stub(Class<T> type, String name) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "getUniqueId", "toString" -> name;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                }));
    }
}
