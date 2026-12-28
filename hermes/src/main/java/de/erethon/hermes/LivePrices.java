package de.erethon.hermes;

import de.erethon.aether.Aether;
import de.erethon.aether.combat.MobExperience;
import de.erethon.factions.Factions;
import de.erethon.factions.region.living.LivingConfig;
import de.erethon.hecate.progression.LevelUtil;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the plugins on this server pay. */
final class LivePrices implements PayoutReceipt.Prices {

    @Override
    public long nextLevel(int level) {
        return LevelUtil.getXpForNextLevel(level, LevelUtil.CHARACTER_BASE_XP, LevelUtil.CHARACTER_GROWTH_FACTOR);
    }

    @Override
    public Long kill(String mob, int mobLevel, int level, double part) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Aether")) return null;
        var data = Aether.getInstance().getCreatureManager().getCreatures().stream().filter(each -> each.getID().equalsIgnoreCase(mob)).findFirst().orElse(null);
        if (data == null) return null;
        var info = data.getCompositeLevelInfoForLevel(mobLevel);
        boolean gives = info != null && info.loot() != null ? info.loot().xpRange().max() > 0 : data.getDropXP() > 0;
        if (!gives) return 0L;
        var curves = Aether.getInstance().getMobAttributeCurves();
        var health = curves.get(Attributes.MAX_HEALTH);
        var ranks = Aether.getInstance().getMobRanks();
        double ordinary = health == null ? 0 : ranks.multiplier(null, Attributes.MAX_HEALTH) * health.valueAt(mobLevel);
        double own = data.usesAttributeCurves(true, curves.keySet()) && health != null ? ranks.multiplier(data.getRank(), Attributes.MAX_HEALTH) * health.valueAt(mobLevel)
                : data.getConfiguredAttribute(Attributes.MAX_HEALTH);
        return LevelUtil.characterReward(MobExperience.share(own, ordinary) * part, mobLevel, level);
    }

    @Override
    public List<PayoutReceipt.Line> region(int level, boolean group) {
        LivingConfig config = living();
        if (config == null) return List.of();
        List<PayoutReceipt.Line> lines = new ArrayList<>();
        var band = config.contracts().band(level);
        double factor = group ? 1 + config.contracts().groupBonus() : 1;
        long experience = LevelUtil.characterReward(band.xp() / 100.0 * factor, 0, level);
        List<String> goods = new ArrayList<>();
        if (band.supplies() > 0) goods.add(Math.round(band.supplies() * factor) + " war supplies");
        band.items().forEach((item, amount) -> goods.add(Math.round(amount * factor) + " × " + item));
        lines.add(new PayoutReceipt.Line(PayoutReceipt.Certainty.CONDITIONAL, "With the contract" + (goods.isEmpty() ? "" : ": " + String.join(", ", goods)), "", experience, experience, experience, 0));
        lines.add(text(PayoutReceipt.Certainty.GUARANTEED, "Threat of the region −" + number(config.threat().completed())));
        lines.add(text(PayoutReceipt.Certainty.CONDITIONAL, "Influence of their alliance +" + number(config.influence().perPlayer())));
        return lines;
    }

    private static PayoutReceipt.Line text(PayoutReceipt.Certainty certainty, String text) {
        return new PayoutReceipt.Line(certainty, text, "", 0, 0, 0, 0);
    }

    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static LivingConfig living() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Factions")) return null;
        var regions = Factions.get().getLivingRegions();
        return regions == null ? null : regions.config();
    }

    /** Mobs that a region of this level could send. */
    static Map<String, String> enemies(int level) {
        LivingConfig config = living();
        Map<String, String> result = new HashMap<>();
        if (config == null) return result;
        config.themes().values().stream().filter(theme -> level >= theme.minLevel() && level <= theme.maxLevel()).findFirst()
                .or(() -> config.themes().values().stream().findFirst()).ifPresent(theme -> {
                    first(result, "enemy", theme.enemies());
                    first(result, "archer", theme.archers().isEmpty() ? theme.enemies() : theme.archers());
                    first(result, "leader", theme.leaders());
                });
        first(result, "friend", config.friends());
        return result;
    }

    private static void first(Map<String, String> result, String key, List<String> mobs) {
        if (!mobs.isEmpty()) result.put(key, mobs.getFirst());
    }
}
