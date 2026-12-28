package de.erethon.hermes;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.simulation.Journeys;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayoutReceiptTest {
    private static final PayoutReceipt.Prices PRICES = new PayoutReceipt.Prices() {
        @Override
        public long nextLevel(int level) {
            return 1000;
        }

        @Override
        public Long kill(String mob, int mobLevel, int level, double part) {
            return mob.equals("wolf") ? Math.round(100 * part) : null;
        }

        @Override
        public List<PayoutReceipt.Line> region(int level, boolean group) {
            return List.of();
        }
    };

    private static PayoutReceipt.Share group(String mob) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                rewards:
                  "1":
                    pay: {type: give_currency, currency: herone, amount: 10}
                stages:
                  "0":
                    onStart:
                      enemies: {type: spawn_mob, mob: %1$s, amount: 4, level: 5}
                    objectives:
                      kill: {type: kill_mob, mobs: [%1$s], goal: 4}
                """.formatted(mob));
        EventDraft draft = new EventDraft("fight", yaml, new EventParticipationProfile(1, 1, 0), Journeys.Setting.EVENT, false, null);
        return PayoutReceipt.of(draft, 5, 2, PRICES).roles().stream().filter(role -> role.role().equals("group")).findFirst().orElseThrow();
    }

    @Test
    void separatesWhatIsCertainFromWhatDependsOnTheFight() throws Exception {
        PayoutReceipt.Total total = group("wolf").total();
        assertEquals(10, total.herone());
        assertEquals(0, total.experience());
        assertTrue(total.usualExperience() > 0 && total.usualExperience() < total.mostExperience());
    }

    @Test
    void unknownKillsAreNotNothing() throws Exception {
        assertTrue(group("stranger").total().incomplete());
    }
}
