package de.erethon.hermes;

import de.erethon.questsxl.content.ContentCompiler;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentSource;
import de.erethon.questsxl.content.ContentValidatorRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QxlOverlayTest {
    @Test
    void removingSharedTemplateReportsNewConsumerErrorsOnly() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var templates = new ContentSource(ContentKind.MACRO, "common", "macros/common.yml", """
                templates:
                  greeting:
                    steps:
                      - key: greet
                        type: message
                        message: Hello
                """);
        var event = new ContentSource(ContentKind.EVENT, "market", "events/market.yml", """
                stages:
                  - id: 0
                    onStart:
                      - key: greeting
                        type: use_template
                        template: greeting
                """);
        var existingError = new ContentSource(ContentKind.QUEST, "incomplete", "quests/incomplete.yml", "{}");
        var sources = List.of(templates, event, existingError);
        var candidate = compiler.compileOverlay(sources,
                new ContentSource(templates.kind(), templates.id(), templates.path(), "templates: {}"));

        var errors = QxlOverlay.newDependentErrors(compiler.compile(sources), candidate, Set.of(templates.path()));
        assertEquals(1, errors.size());
        assertEquals(event.path(), errors.getFirst().source());
        assertEquals("QXL-LANGUAGE", errors.getFirst().code());
    }
}
