package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContentNamesTest {

    private static String read(String yaml) {
        return ContentNames.read(yaml.lines().toList());
    }

    @Test
    void findsNamesInAllForms() {
        assertEquals("en=Wood; de=Holz", read("id: x\ndisplayName: en=Wood; de=Holz"));
        assertEquals("Potato Soup", read("key: erethon:potato_soup\nname:\n  en: Potato Soup\n  de: Kartoffelsuppe"));
        assertEquals("Smith's", read("name: 'Smith''s'"));
        assertEquals("Suppe", read("name:\n  en: ''\n  de: Suppe"));
        assertEquals("Baker", read("sender: {en: Baker, de: Bäcker}"));
    }

    @Test
    void ignoresNamesFurtherInside() {
        assertEquals("", read("stages:\n  0:\n    name: Inner"));
        assertEquals("", read("name:\nitems: {}"));
    }
}
