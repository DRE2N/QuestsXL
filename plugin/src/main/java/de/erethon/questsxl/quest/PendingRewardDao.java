package de.erethon.questsxl.quest;

import org.jdbi.v3.sqlobject.config.RegisterRowMapper;
import org.jdbi.v3.sqlobject.customizer.BindMethods;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.util.List;
import java.util.UUID;

@RegisterRowMapper(PendingReward.Mapper.class)
public interface PendingRewardDao {

    @SqlUpdate("""
            CREATE TABLE IF NOT EXISTS q_pending_rewards (
                reward_id UUID PRIMARY KEY,
                character_id UUID NOT NULL REFERENCES Characters(character_id) ON DELETE CASCADE,
                kind VARCHAR(32) NOT NULL,
                source_id VARCHAR(255) NOT NULL,
                data TEXT NOT NULL,
                created_at BIGINT NOT NULL,
                expires_at BIGINT
            )
            """)
    void createTable();

    @SqlUpdate("CREATE INDEX IF NOT EXISTS q_pending_rewards_character ON q_pending_rewards (character_id)")
    void createIndex();

    @SqlUpdate("""
            INSERT INTO q_pending_rewards (reward_id, character_id, kind, source_id, data, created_at, expires_at)
            VALUES (:id, :characterId, :kind, :source, :data, :createdAt, :expiresAt)
            """)
    void add(@BindMethods PendingReward reward);

    /** In the order in which they were earned. */
    @SqlQuery("SELECT * FROM q_pending_rewards WHERE character_id = ? AND (expires_at IS NULL OR expires_at > ?) ORDER BY created_at, kind")
    List<PendingReward> find(UUID characterId, long now);

    @SqlUpdate("DELETE FROM q_pending_rewards WHERE reward_id = ?")
    int remove(UUID id);

    @SqlUpdate("DELETE FROM q_pending_rewards WHERE expires_at <= ?")
    void removeExpired(long now);
}
