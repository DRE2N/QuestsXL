package de.erethon.questsxl.quest;

import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.action.QAction;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Chronicle settings: marks earned from periodic quests, rerolls and the rotating weekly offers marks can buy.
 */
public class ChronicleSettings {

    public record Offer(String id, QTranslatable name, int price, List<QAction> actions) { }

    private boolean enabled = true;
    private String markScore = "chronicle_marks";
    private int marksPerDaily = 1;
    private int marksPerWeekly = 3;
    private int marksDailyBonus = 2;
    private int marksWeeklyBonus = 5;
    private int marksPerMasteryPoint = 1;
    private int dailyRerolls = 1;
    private int weeklyRerolls = 1;
    private int rerollCost = 0;
    private int offersPerWeek = 4;
    private final List<Offer> offers = new ArrayList<>();

    public void load(ConfigurationSection section, String fileName) {
        offers.clear();
        if (section == null) {
            enabled = false;
            return;
        }
        enabled = section.getBoolean("enabled", true);
        markScore = section.getString("markScore", "chronicle_marks");
        marksPerDaily = Math.max(0, section.getInt("marks.perDaily", 1));
        marksPerWeekly = Math.max(0, section.getInt("marks.perWeekly", 3));
        marksDailyBonus = Math.max(0, section.getInt("marks.dailyBonus", 2));
        marksWeeklyBonus = Math.max(0, section.getInt("marks.weeklyBonus", 5));
        marksPerMasteryPoint = Math.max(0, section.getInt("marks.perMasteryPoint", 1));
        dailyRerolls = Math.max(0, section.getInt("rerolls.daily", 1));
        weeklyRerolls = Math.max(0, section.getInt("rerolls.weekly", 1));
        rerollCost = Math.max(0, section.getInt("rerolls.cost", 0));
        offersPerWeek = Math.max(1, section.getInt("shop.offersPerWeek", 4));
        ConfigurationSection offerSection = section.getConfigurationSection("shop.offers");
        if (offerSection == null) return;
        for (String id : offerSection.getKeys(false)) {
            ConfigurationSection offer = offerSection.getConfigurationSection(id);
            if (offer == null) continue;
            List<QAction> actions = new ArrayList<>();
            if (offer.contains("actions")) {
                @SuppressWarnings("unchecked")
                Collection<? extends QAction> loaded = (Collection<? extends QAction>) QConfigLoader.load(
                        null, "actions", offer, QRegistries.ACTIONS, fileName);
                if (loaded != null) actions.addAll(loaded);
            }
            offers.add(new Offer(id, QTranslatable.fromString(offer.getString("name", id)),
                    Math.max(0, offer.getInt("price", 10)), List.copyOf(actions)));
        }
    }

    /** Offers of the given week. The selection is the same for everyone and changes every week. */
    public List<Offer> offersForWeek(long weekIndex) {
        List<Offer> shuffled = new ArrayList<>(offers);
        Collections.shuffle(shuffled, new Random(weekIndex * 31L + 7L));
        return shuffled.subList(0, Math.min(offersPerWeek, shuffled.size()));
    }

    public static List<String> validate(ConfigurationSection section) {
        List<String> problems = new ArrayList<>();
        if (section == null) return problems;
        for (String key : List.of("marks.perDaily", "marks.perWeekly", "marks.dailyBonus", "marks.weeklyBonus", "marks.perMasteryPoint",
                "rerolls.daily", "rerolls.weekly", "rerolls.cost")) {
            if (section.contains(key) && (!section.isInt(key) || section.getInt(key) < 0)) {
                problems.add("chronicle." + key + " must be a whole number of at least 0");
            }
        }
        if (section.contains("shop.offersPerWeek") && (!section.isInt("shop.offersPerWeek") || section.getInt("shop.offersPerWeek") < 1)) {
            problems.add("chronicle.shop.offersPerWeek must be at least 1");
        }
        String score = section.getString("markScore", "chronicle_marks");
        if (score == null || score.isBlank() || score.contains(" ")) {
            problems.add("chronicle.markScore must be a score id without spaces");
        }
        ConfigurationSection offers = section.getConfigurationSection("shop.offers");
        if (offers != null) {
            for (String id : offers.getKeys(false)) {
                ConfigurationSection offer = offers.getConfigurationSection(id);
                if (offer == null) {
                    problems.add("chronicle.shop.offers." + id + " must be a section");
                    continue;
                }
                if (!offer.isInt("price") || offer.getInt("price") < 0) {
                    problems.add("chronicle.shop.offers." + id + ".price must be a whole number of at least 0");
                }
                if (!offer.contains("actions")) {
                    problems.add("chronicle.shop.offers." + id + " has no actions, buying it would give nothing");
                }
            }
        }
        return problems;
    }

    public boolean enabled() { return enabled; }
    public String markScore() { return markScore; }
    public int marksPerDaily() { return marksPerDaily; }
    public int marksPerWeekly() { return marksPerWeekly; }
    public int marksDailyBonus() { return marksDailyBonus; }
    public int marksWeeklyBonus() { return marksWeeklyBonus; }
    /** For mastery points earned once every mastery is unlocked. */
    public int marksPerMasteryPoint() { return marksPerMasteryPoint; }
    public int dailyRerolls() { return dailyRerolls; }
    public int weeklyRerolls() { return weeklyRerolls; }
    public int rerollCost() { return rerollCost; }
    public List<Offer> offers() { return List.copyOf(offers); }
}
