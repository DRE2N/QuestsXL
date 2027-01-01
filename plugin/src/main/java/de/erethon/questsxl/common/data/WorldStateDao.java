package de.erethon.questsxl.common.data;

import org.jdbi.v3.sqlobject.config.KeyColumn;
import org.jdbi.v3.sqlobject.config.ValueColumn;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.util.List;
import java.util.Map;

/** What belongs to the world and not to a character. */
public interface WorldStateDao {

    @SqlQuery("SELECT score_name, score_value FROM q_global_scores")
    @KeyColumn("score_name")
    @ValueColumn("score_value")
    Map<String, Integer> getGlobalScores();

    @SqlUpdate("INSERT INTO q_global_scores (score_name, score_value) VALUES (?, ?) ON CONFLICT (score_name) DO UPDATE SET score_value = EXCLUDED.score_value")
    void setGlobalScore(String score, int value);

    /**
     * Where an event chain is.
     *
     * @param event       the next event, or the current one while it runs
     * @param availableAt when it can start, in milliseconds
     * @param expiresAt   when the chain begins anew
     */
    record ChainState(String chain, String event, long availableAt, long expiresAt) {
    }

    @SqlQuery("SELECT chain_id, event_id, available_at, expires_at FROM q_event_chain_state")
    List<ChainState> getChainStates();

    @SqlUpdate("INSERT INTO q_event_chain_state (chain_id, event_id, available_at, expires_at) VALUES (?, ?, ?, ?) ON CONFLICT (chain_id) DO UPDATE SET event_id = EXCLUDED.event_id, available_at = EXCLUDED.available_at, expires_at = EXCLUDED.expires_at")
    void setChainState(String chain, String event, long availableAt, long expiresAt);

    @SqlUpdate("DELETE FROM q_event_chain_state WHERE chain_id = ?")
    void removeChainState(String chain);
}
