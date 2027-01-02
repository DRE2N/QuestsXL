package de.erethon.questsxl.quest;

import de.erethon.questsxl.player.QPlayerDao;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.postgres.PostgresPlugin;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = ".+")
class PeriodicCompletionTest {

    /** The bonus is stored together with the quest, so an error there would lose the quest as well. */
    @Test
    void theLastDailyQuestEarnsTheBonusOnce() {
        UUID character = UUID.randomUUID();
        try (var handle = Jdbi.create(System.getenv("TEST_DATABASE_URL")).installPlugin(new SqlObjectPlugin()).installPlugin(new PostgresPlugin()).open()) {
            handle.execute("""
                    CREATE TEMP TABLE q_character_periodic_progress (
                        character_id UUID NOT NULL, quest_type VARCHAR(16) NOT NULL, quest_id VARCHAR(255) NOT NULL,
                        completed_at BIGINT NOT NULL, bonus_claimed BOOLEAN NOT NULL DEFAULT FALSE,
                        PRIMARY KEY (character_id, quest_type, quest_id))""");
            handle.registerRowMapper(QPlayerDao.PeriodicQuestProgressData.class, (row, context) -> new QPlayerDao.PeriodicQuestProgressData(
                    row.getString("quest_id"), row.getLong("completed_at"), row.getBoolean("bonus_claimed")));
            QPlayerDao dao = handle.attach(QPlayerDao.class);
            var first = new PeriodicQuestManager.Completion(character, "a", true, false, Set.of("a", "b"), Set.of());
            var last = new PeriodicQuestManager.Completion(character, "b", true, false, Set.of("a", "b"), Set.of());
            assertEquals(List.of(PendingReward.Kind.DAILY), first.store(dao).earned());
            assertEquals(List.of(PendingReward.Kind.DAILY, PendingReward.Kind.DAILY_BONUS), last.store(dao).earned());
            assertEquals(true, dao.getPeriodicBonusClaimed(character, "DAILY").orElseThrow());
        }
    }
}
