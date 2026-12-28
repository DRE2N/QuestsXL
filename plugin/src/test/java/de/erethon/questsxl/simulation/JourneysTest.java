package de.erethon.questsxl.simulation;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JourneysTest {
    private static Journeys fight(EventParticipationProfile profile) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                rewards:
                  "1":
                    pay: {type: give_currency, currency: herone, amount: 10}
                stages:
                  "0":
                    onStart:
                      wolves: {type: spawn_mob, mob: wolf, amount: 3, level: 5}
                    objectives:
                      kill: {type: kill_mob, mobs: [wolf], goal: 3}
                """);
        return Journeys.event("fight", yaml, profile, 4, Journeys.Setting.EVENT);
    }

    @Test
    void healersAreOnlyPaidIfSupportCounts() throws Exception {
        assertEquals(Journeys.State.BROKEN, fight(new EventParticipationProfile(1, 1, 0)).get("healer").state());
        assertEquals(Journeys.State.KEPT, fight(new EventParticipationProfile(1, 1, 1)).get("healer").state());
    }
}
