package de.erethon.questsxl.quest;

import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Something that a character has earned and not received yet.
 *
 * @param source    id of the quest or event it comes from
 * @param data      what the kind needs to pay it
 * @param expiresAt in milliseconds, null if it waits forever
 */
public record PendingReward(UUID id, UUID characterId, Kind kind, String source, String data, long createdAt, Long expiresAt) {

    public enum Kind {
        QUEST, DAILY, WEEKLY, DAILY_BONUS, WEEKLY_BONUS,
        /** For an event that the character left before its end. */
        EVENT,
        /** Chronicle marks that go back to their owner. */
        MARKS
    }

    public static PendingReward of(UUID characterId, Kind kind, String source, String data, Long expiresAt) {
        return new PendingReward(UUID.randomUUID(), characterId, kind, source, data, System.currentTimeMillis(), expiresAt);
    }

    public static final class Mapper implements RowMapper<PendingReward> {
        @Override
        public PendingReward map(ResultSet rs, StatementContext ctx) throws SQLException {
            return new PendingReward(rs.getObject("reward_id", UUID.class), rs.getObject("character_id", UUID.class), Kind.valueOf(rs.getString("kind")),
                    rs.getString("source_id"), rs.getString("data"), rs.getLong("created_at"), rs.getObject("expires_at", Long.class));
        }
    }
}
