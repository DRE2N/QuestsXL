package de.erethon.questsxl.component.condition;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hephaestus.jobs.JobDatabaseManager;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@QLoadableDoc(
        value = "job",
        description = "Checks if the player has a specific job.",
        shortExample = "job: job=armorsmith",
        longExample = {
                "job:",
                "  job: armorsmith",
        }
)
public class JobCondition extends QBaseCondition {

    private Hecate hecate = Hecate.getInstance();

    @QParamDoc(name = "job", description = "The ID of the job to check for.", required = true)
    private String jobID;

    @Override
    public boolean checkInternal(Quester quester) {
        publishVariables(Map.of("job_id", new QVariable("")));
        if (jobID == null || jobID.isBlank()) {
            QuestsXL.get().getLogger().warning("JobCondition is missing its required job parameter.");
            return fail(quester);
        }
        JobDatabaseManager jobDatabaseManager = QuestsXL.get().getJobDatabaseManager();
        if (jobDatabaseManager == null || hecate == null) {
            QuestsXL.get().getLogger().warning("JobCondition used but Hephaestus is not installed.");
            return fail(quester);
        }
        if (quester instanceof QPlayer player) {
            Player bPlayer = player.getPlayer();
            HCharacter charData = hecate.getDatabaseManager().getCurrentCharacter(bPlayer);
            if (charData == null) {
                return fail(quester);
            }
            Optional<String> currentJobID = player.getCurrentJobId();
            if (currentJobID.isPresent()) {
                String currentJobId = currentJobID.get();
                publishVariables(Map.of("job_id", new QVariable(currentJobId)));
                if (currentJobId.equalsIgnoreCase(jobID)) {
                    return success(quester);
                }
                return fail(quester);
            }
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        String configuredJobId = cfg.getString("job");
        jobID = configuredJobId == null ? null : configuredJobId.trim();
    }
}
