package de.erethon.questsxl.quest;

import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.postgres.PostgresPlugin;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = ".+")
class PendingRewardDaoTest {

    private final UUID character = UUID.randomUUID();
    private Handle handle;
    private PendingRewardDao dao;

    @BeforeEach
    void connect() {
        handle = Jdbi.create(System.getenv("TEST_DATABASE_URL")).installPlugin(new SqlObjectPlugin()).installPlugin(new PostgresPlugin()).open();
        handle.execute("CREATE SCHEMA IF NOT EXISTS qxl_test");
        handle.execute("SET search_path TO qxl_test");
        handle.execute("CREATE TABLE IF NOT EXISTS Characters (character_id UUID PRIMARY KEY)");
        dao = handle.attach(PendingRewardDao.class);
        dao.createTable();
        dao.createIndex();
        handle.execute("INSERT INTO Characters (character_id) VALUES (?)", character);
    }

    @AfterEach
    void close() {
        handle.close();
    }

    private PendingReward reward(PendingReward.Kind kind, Long expiresAt) {
        return PendingReward.of(character, kind, "the_mill", "{\"name\":\"Mühle\"}", expiresAt);
    }

    @Test
    void aRewardIsThereUntilItIsRemovedOnce() {
        PendingReward quest = reward(PendingReward.Kind.QUEST, null);
        dao.add(quest);
        assertEquals(List.of(quest), dao.find(character, System.currentTimeMillis()));
        assertEquals(List.of(), dao.find(UUID.randomUUID(), System.currentTimeMillis()));
        assertEquals(1, dao.remove(quest.id()));
        assertEquals(0, dao.remove(quest.id()));
        assertEquals(List.of(), dao.find(character, System.currentTimeMillis()));
    }

    @Test
    void onlyWhatHasAnEndExpires() {
        long now = System.currentTimeMillis();
        PendingReward forever = reward(PendingReward.Kind.MARKS, null);
        dao.add(forever);
        dao.add(reward(PendingReward.Kind.EVENT, now - 1));
        assertEquals(List.of(forever), dao.find(character, now));
        dao.removeExpired(now);
        assertEquals(List.of(forever), dao.find(character, 0));
    }

    @Test
    void nothingIsNotedIfTheQuestCannotBeCompleted() {
        assertThrows(IllegalStateException.class, () -> handle.useTransaction(transaction -> {
            transaction.attach(PendingRewardDao.class).add(reward(PendingReward.Kind.QUEST, null));
            throw new IllegalStateException();
        }));
        assertEquals(List.of(), dao.find(character, System.currentTimeMillis()));
    }
}
