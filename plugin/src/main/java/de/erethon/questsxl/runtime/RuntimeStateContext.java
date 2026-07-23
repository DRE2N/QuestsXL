package de.erethon.questsxl.runtime;

import de.erethon.questsxl.common.ObjectiveHolder;

public record RuntimeStateContext(ObjectiveHolder holder, RuntimeScope scope) {
}
