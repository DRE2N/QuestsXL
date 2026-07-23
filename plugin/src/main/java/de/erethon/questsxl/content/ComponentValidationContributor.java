package de.erethon.questsxl.content;

import java.util.List;

/** Implement on a component to register its mechanical authoring checks with its normal QRegistry entry. */
public interface ComponentValidationContributor {
    default List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of();
    }

    /**
     * Groups of interchangeable parameters where at least one value is required.
     * Parameters in these groups replace their individual {@link de.erethon.questsxl.common.doc.QParamDoc}
     * required check, allowing components to own aliases and legacy input shapes without central switches.
     */
    default List<List<String>> requiredParameterGroups() {
        return List.of();
    }
}
