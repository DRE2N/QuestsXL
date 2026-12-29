package de.erethon.questsxl.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DialogueChecksTest {

    @Test
    void acceptsADialogueThatWorks() {
        assertEquals(List.of(), check("""
                stages:
                  '0':
                    id: hello
                    messages: ['en=Hi;de=Hallo|40', 'en=Well?;de=Und?']
                    autoNext: false
                    options: ['text=en=More;de=Mehr|next=1', 'text=en=Bye;de=Ade|default=true']
                  '1': {id: more, messages: ['en=More'], autoNext: true}
                  '2': {id: end, messages: ['en=Bye']}
                """));
    }

    @Test
    void findsWhatPlayersNeverSee() {
        assertEquals(List.of("QXL-DIALOGUE-OPTIONS-IGNORED stages.0.options", "QXL-DIALOGUE-LONG-LINE stages.0.messages[1]", "QXL-DIALOGUE-UNREACHABLE stages.2"), check("""
                stages:
                  '0': {id: hello, messages: ['en=Hi', 'en=Well?;de=%s'], options: ['text=en=Go|next=2']}
                  '1': {id: more, messages: ['en=More'], autoNext: false}
                  '2': {id: end, messages: ['en=Bye']}
                """.formatted("Tja ".repeat(50) + "und?")));
    }

    @Test
    void needsAStart() {
        assertEquals(List.of("QXL-DIALOGUE-NO-START stages"), check("stages: {'1': {id: hello, messages: ['en=Hi']}}"));
    }

    private static List<String> check(String yaml) {
        return new ContentCompiler(new ContentValidatorRegistry()).compile(List.of(
                        new ContentSource(ContentKind.DIALOGUE, "test", "dialogues/test.yml", yaml))).diagnostics().stream()
                .map(found -> found.code() + " " + found.path()).toList();
    }
}
