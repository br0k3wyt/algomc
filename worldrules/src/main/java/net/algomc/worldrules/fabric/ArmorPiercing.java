package net.algomc.worldrules.fabric;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/** Piercing and Impaling ignore a share of the target's armor. */
public final class ArmorPiercing {
    private ArmorPiercing() {}

    private static int level(ServerLevel level, ResourceKey<Enchantment> key, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key)
            .map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
    }

    private static boolean wet(LivingEntity target) {
        return target.isInWater() || target.level().isRainingAt(target.blockPosition());
    }

    /** Fraction of armor to ignore for this hit (0 to 1). */
    public static double ignoredFraction(LivingEntity target, DamageSource source) {
        if (!(target.level() instanceof ServerLevel level)) return 0;
        WorldRulesConfig c = WorldRulesMod.cfg();
        var direct = source.getDirectEntity();
        if (direct instanceof ThrownTrident trident) {
            if (level(level, Enchantments.IMPALING, trident.getWeaponItem()) > 0) {
                return wet(target) ? c.impalingThrownWetArmorIgnore : c.impalingThrownArmorIgnore;
            }
            return 0;
        }
        if (direct instanceof AbstractArrow arrow) {
            return arrow.getPierceLevel() > 0 ? c.piercingArmorIgnore : 0;
        }
        if (direct instanceof LivingEntity attacker && direct == source.getEntity()) {
            ItemStack weapon = attacker.getMainHandItem();
            if (weapon.is(Items.TRIDENT) && level(level, Enchantments.IMPALING, weapon) > 0 && wet(target)) {
                return c.impalingMeleeWetArmorIgnore;
            }
        }
        return 0;
    }
}
