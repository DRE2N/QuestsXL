package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BundleCheckTest {
    private static final ContentUses.File QUEST = ContentUses.read(HermesContentType.QUESTS, "a/Hunt.yml", """
            displayName: en=The hunt; de=Die Jagd
            stages:
              0:
                objectives:
                  kill: {type: kill_mob, mobs: [old_wolf]}
            """);
    private static final ContentUses.File MOB = ContentUses.read(HermesContentType.AETHER_MOBS, "old_wolf.yml", "displayName: en=Old wolf; de=Alter Wolf");

    private static BundleCheck check(ContentUses.File file, List<ContentUses.File> live, Map<ContentUses.File, String> drafts) {
        return BundleCheck.of(List.of(new BundleCheck.Item(null, file)), live, drafts, reference -> false);
    }

    @Test
    void namesTheDraftOfSomebodyElse() {
        BundleCheck.Issue issue = check(QUEST, List.of(), Map.of(MOB, "Mira")).issues().getFirst();
        assertTrue(issue.error());
        assertEquals("Mira", issue.needed().author());
        assertEquals(List.of("en=The hunt; de=Die Jagd"), issue.affects());
    }

    @Test
    void findsWhoUsesAMob() {
        BundleCheck check = check(MOB, List.of(QUEST), Map.of());
        assertEquals("Hunt", check.uses().getFirst().users().getFirst().id());
        assertTrue(check.issues().isEmpty());
    }

    @Test
    void findsTheDungeonsOfAMob() {
        ContentUses.File dungeon = ContentUses.read(HermesContentType.ARIADNE_DUNGEONS, "Lair.yml", """
                creatures: {swarm: [{id: young_wolf}], guardian: [{id: Old_Wolf, health: 2, settings: {howl: {wolves: 3}}}]}
                floorStyles: {2: {creatures: {elite: [{id: old_wolf}]}}}
                """);
        ContentUses.Use use = ContentUses.of(MOB, List.of(dungeon)).getFirst();
        assertEquals("Lair", use.id());
        assertEquals("creatures.guardian[0].id", use.at());
    }

    @Test
    void findsAnItemInRecipesAndAnswers() {
        ContentUses.File beer = ContentUses.read(HermesContentType.HEPHAESTUS_ITEMS, "beer.yml", "key: erethon:beer");
        ContentUses.File recipes = ContentUses.read(HermesContentType.HEPHAESTUS_JOB_RECIPES, "cook.yml", "recipes: {stew: {ingredients: {'0': {itemId: 'erethon:beer'}}}, beer_keg: {result: {itemId: 'erethon:beer'}}}");
        ContentUses.File talk = ContentUses.read(HermesContentType.DIALOGUES, "Bartender.yml", "options: ['text=en=A beer;de=Ein Bier|actions=give_item: item=erethon:beer; amount=1']");
        assertEquals(List.of("cook.yml#stew", "cook.yml#beer_keg", "Bartender.yml"), ContentUses.of(beer, List.of(recipes, talk)).stream().map(ContentUses.Use::path).toList());
    }

    @Test
    void tellsWhenSomethingThatIsUsedGoesAway() {
        ContentUses.File before = ContentUses.read(HermesContentType.FACTIONS_HOME, "home.yml", "residents: {miner: {name: Mira}, smith: {name: Tom}}");
        ContentUses.File after = ContentUses.read(HermesContentType.FACTIONS_HOME, "home.yml", "residents: {smith: {name: Tom}}");
        ContentUses.File quest = ContentUses.read(HermesContentType.QUESTS, "Rescue.yml", "onFinish: {rescue: {type: rescue_resident, resident: miner}}");
        BundleCheck check = BundleCheck.of(List.of(new BundleCheck.Item(before, after)), List.of(before, quest), Map.of(), reference -> false);
        assertEquals("Still used", check.issues().getFirst().title());
    }
}
