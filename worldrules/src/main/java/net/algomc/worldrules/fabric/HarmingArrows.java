package net.algomc.worldrules.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.alchemy.PotionContents;

/** Harming arrows: 3 / 4 damage, unreliable from an undercharged bow, and same-effect arrows apply once a second. */
public final class HarmingArrows {
    private static final Map<LivingEntity, Map<Holder<MobEffect>, Long>> RECENT = new WeakHashMap<>();

    private HarmingArrows() {}

    private static PotionContents contents(Arrow arrow) {
        return arrow.getPickupItemStackOrigin().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    /** Harming damage for an arrow (by the strongest Harming effect on it), or null if it has none. */
    public static Double harmingDamage(PotionContents contents) {
        int best = -1;
        for (MobEffectInstance e : contents.getAllEffects()) {
            if (e.getEffect() == MobEffects.INSTANT_DAMAGE) best = Math.max(best, e.getAmplifier());
        }
        if (best < 0) return null;
        WorldRulesConfig c = WorldRulesMod.cfg();
        return best == 0 ? c.harmingIDamage : c.harmingIIDamage;
    }

    public static Double chargedDamage(Arrow arrow) {
        return harmingDamage(contents(arrow));
    }

    public static void applyEffects(Arrow arrow, LivingEntity mob, PotionContents contents, Consumer<MobEffectInstance> apply, float scale) {
        WorldRulesConfig c = WorldRulesMod.cfg();
        long now = System.currentTimeMillis();
        Map<Holder<MobEffect>, Long> recent = RECENT.computeIfAbsent(mob, m -> new HashMap<>());
        boolean[] harmingSeen = {false};
        contents.forEachEffect(effect -> {
            Holder<MobEffect> type = effect.getEffect();
            Long last = recent.get(type);
            if (last != null && now - last < c.arrowEffectWindowMillis) return;
            if (type == MobEffects.INSTANT_DAMAGE) {
                if (harmingSeen[0]) return;
                harmingSeen[0] = true;
                // Fully charged: already dealt as the arrow's damage.
                if (arrow.isCritArrow()) {
                    recent.put(type, now);
                    return;
                }
                if (mob.getRandom().nextDouble() < c.unchargedHarmingFailChance) return;
                recent.put(type, now);
                if (mob.level() instanceof ServerLevel level) {
                    double dmg = effect.getAmplifier() == 0 ? c.harmingIDamage : c.harmingIIDamage;
                    mob.setInvulnerableTime(0);
                    mob.hurtServer(level, level.damageSources().indirectMagic(arrow, arrow.getOwner()), (float) dmg);
                }
                return;
            }
            recent.put(type, now);
            apply.accept(effect);
        }, scale);
    }
}
