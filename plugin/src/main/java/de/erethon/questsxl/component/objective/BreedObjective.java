package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.content.ComponentNode;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ComponentValidators;
import de.erethon.questsxl.content.ContentValidator;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityBreedEvent;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.List;

@QLoadableDoc(
        value = "breed",
        description = "This objective is completed when the player breeds two entities.",
        shortExample = "breed: entity_type=pig,cow,sheep",
        longExample = {
                "breed:",
                "  entity_type: cow,pig,sheep"
        }
)
public class BreedObjective extends QBaseObjective<EntityBreedEvent> implements ComponentValidationContributor {

    @QParamDoc(name = "entity_type", description = "The entity type(s) that have to be bred (comma-separated for multiple types)", required = true)
    private final Set<EntityType> entityTypes = new HashSet<>();

    @Override
    public void check(ActiveObjective active, EntityBreedEvent e) {
        if (!(e.getBreeder() instanceof Player player)) return;
        QPlayer eventPlayer = getRelevantPlayer(active, player);
        if (eventPlayer == null) return;
        if (!entityTypes.isEmpty() && !entityTypes.contains(e.getMother().getType())) return;
        if (!conditions(eventPlayer, eventPlayer)) return;
        setRuntimeVariables(active, Map.of(
                "progress", new QVariable(active.getProgress() + 1),
                "goal", new QVariable(progressGoal),
                "entity_type", new QVariable(e.getMother().getType().name())));
        checkCompletion(active, this, eventPlayer);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        String entityTypeStr = cfg.getString("entity_type");
        String[] types = entityTypeStr != null
                ? entityTypeStr.split(",")
                : cfg.getStringArray("entity_type", new String[0]);
        if (types.length == 0) {
            plugin.addRuntimeError(new FriendlyError(cfg.getName(), "Missing entity_type parameter", "No entity types specified", "Make sure to specify at least one entity type."));
            return;
        }

        for (String type : types) {
            String trimmedType = type.trim().toUpperCase(Locale.ROOT);
            if (trimmedType.isEmpty()) {
                continue;
            }
            //noinspection UnstableApiUsage
            EntityType entityType = EntityType.fromName(trimmedType);
            if (entityType == null) {
                plugin.addRuntimeError(new FriendlyError(cfg.getName(), "Invalid entity type: " + trimmedType, "Unknown entity type", "Make sure the entity type is spelled correctly."));
            } else {
                entityTypes.add(entityType);
            }
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Breed; de=Züchten");
    }

    @Override
    public Class<EntityBreedEvent> getEventType() {
        return EntityBreedEvent.class;
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.enumList("entity_type", EntityType.class, "Entity type"));
    }
}
