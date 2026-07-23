package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.instancing.BlockCollectionManager;
import de.erethon.questsxl.livingworld.instancing.InstancedBlockCollection;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ComponentValidators;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentValidator;
import de.erethon.questsxl.content.ComponentNode;

import java.util.List;

@QLoadableDoc(
        value = "show_ibc",
        description = "Shows an Instanced Block Collection to the player.",
        shortExample = "show_ibc: ibc=example_collection",
        longExample = {
                "show_ibc:",
                "  ibc: example_collection"
        }
)
public class ShowIBCAction extends QBaseAction implements ComponentValidationContributor {

    BlockCollectionManager manager = QuestsXL.get().getBlockCollectionManager();

    @QParamDoc(name = "ibc", description = "The ID of the collection to show", required = true)
    InstancedBlockCollection collection = null;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester,  (QPlayer player) -> collection.show(player.getPlayer()));
        onFinish(quester);
    }

    @Override
    public void load(QConfig cfg) {
        collection = manager.getByID(cfg.getString("ibc"));
        if (collection == null) {
            throw new RuntimeException("Collection " + cfg.getString("ibc") + " does not exist.");
        }
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.requiredSymbol("ibc", ContentKind.BLOCK_COLLECTION,
                "Collection", "QXL-UNKNOWN-BLOCK-COLLECTION"));
    }
}
