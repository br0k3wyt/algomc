package net.algomc.worldrules.fabric;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.algomc.core.util.Msg;
import net.algomc.worldrules.logic.HorseSpeed;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Horses: gradual ride-up, a hidden stride stat (extra speed when kept at top speed), the sugar cane boost,
 * /horse, and the action-bar speedometer for horses, minecarts and gliding.
 */
public final class Horses {
    private Horses() {}

    private static final String ROLLED = "algomc_speed_rolled";
    private static final String STRIDE = "algomc_stride:";
    private static final Identifier RAMP = Identifier.fromNamespaceAndPath("algomc", "ride_up");
    private static final Random RANDOM = new Random();

    private static final class Ride {
        double ramp;
        int fullTicks;
    }

    private static final class Boost {
        double charges = -1;
        long chargesAt;
        long lastUse = Long.MIN_VALUE / 2;
        long speedUntil = -1;
    }

    private static final Map<UUID, Ride> RIDES = new HashMap<>();
    private static final Map<UUID, Boost> BOOSTS = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static int ticks;

    static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Horse h) rollSpeed(h);
            if (entity instanceof AbstractHorse h && !h.isBaby()) strideOf(h);
        });
        ServerTickEvents.END_SERVER_TICK.register(Horses::tick);
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer p) || !(p.getVehicle() instanceof AbstractHorse horse)) return InteractionResult.PASS;
            if (!p.getItemInHand(hand).is(Items.SUGAR_CANE) || !WorldRulesMod.cfg().horseSugarCaneBoost) return InteractionResult.PASS;
            if (useSugarCane(p, horse, (ServerLevel) level) && !p.isCreative()) p.getItemInHand(hand).shrink(1);
            return InteractionResult.SUCCESS;
        });
        CommandRegistrationCallback.EVENT.register((d, r, e) -> d.register(Commands.literal("horse").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            AbstractHorse h = p.getVehicle() instanceof AbstractHorse v ? v : lookedAt(p);
            if (h == null) {
                p.sendSystemMessage(Msg.error("Ride a horse or look at one to see its stats."));
                return 0;
            }
            showStats(p, h);
            return 1;
        })));
    }

    // ---------------------------------------------------------------- stats

    /** Off by default: wild horses keep vanilla speeds. */
    static void rollSpeed(Horse h) {
        if (h.entityTags().contains(ROLLED)) return;
        h.addTag(ROLLED);
        if (h.isBaby()) return;
        var c = WorldRulesMod.cfg();
        if (!c.horseSpeedRolls) return;
        double bps = HorseSpeed.roll(RANDOM.nextDouble(), c.horseMinSpeedBps, c.horseMaxSpeedBps, c.horseTargetSpeedBps, c.horseTargetShare);
        AttributeInstance a = h.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a != null) a.setBaseValue(bps / HorseSpeed.BPS_PER_ATTRIBUTE);
    }

    /** The horse's stride (0 to horseMaxStride), rolled like vanilla stats the first time it's needed. */
    public static double strideOf(AbstractHorse h) {
        for (String t : h.entityTags()) {
            if (t.startsWith(STRIDE)) {
                try {
                    return Double.parseDouble(t.substring(STRIDE.length()));
                } catch (NumberFormatException ignored) {
                    // re-roll below
                }
            }
        }
        double max = WorldRulesMod.cfg().horseMaxStride;
        double v = max * (RANDOM.nextDouble() + RANDOM.nextDouble() + RANDOM.nextDouble()) / 3.0;
        setStride(h, v);
        return v;
    }

    static void setStride(AbstractHorse h, double v) {
        h.entityTags().removeIf(t -> t.startsWith(STRIDE));
        h.addTag(STRIDE + String.format(java.util.Locale.ROOT, "%.4f", v));
    }

    public static void inheritStride(AbstractHorse a, AbstractHorse b, AbstractHorse baby) {
        double max = WorldRulesMod.cfg().horseMaxStride;
        setStride(baby, HorseSpeed.offspring(strideOf(a), strideOf(b), 0, max, RANDOM.nextInt(3)));
    }

    private static AbstractHorse lookedAt(ServerPlayer p) {
        AbstractHorse best = null;
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1.0f);
        double bestDot = 0.95;
        for (AbstractHorse h : p.level().getEntitiesOfClass(AbstractHorse.class, p.getBoundingBox().inflate(6))) {
            Vec3 to = h.position().add(0, h.getBbHeight() / 2, 0).subtract(eye);
            double dot = to.normalize().dot(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = h;
            }
        }
        return best;
    }

    private static void showStats(ServerPlayer p, AbstractHorse h) {
        double speed = h.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * HorseSpeed.BPS_PER_ATTRIBUTE;
        double jump = h.getAttributeBaseValue(Attributes.JUMP_STRENGTH);
        double jumpBlocks = -0.1817584952 * jump * jump * jump + 3.689713992 * jump * jump + 2.128599134 * jump - 0.343930367;
        double health = h.getAttributeBaseValue(Attributes.MAX_HEALTH);
        Boost b = boost(h, System.currentTimeMillis());
        p.sendSystemMessage(Msg.highlight(h.getDisplayName().getString() + (h.isBaby() ? " (foal)" : "")));
        p.sendSystemMessage(Msg.info(String.format(java.util.Locale.ROOT, " Speed %.1f b/s, jump %.1f blocks, health %.0f (%.1f hearts)", speed, jumpBlocks, health, health / 2)));
        p.sendSystemMessage(Msg.info(String.format(java.util.Locale.ROOT, " Stride +%.1f%% after %ss at top speed. Sugar cane boosts: %d/%d",
            strideOf(h) * 100, fmt(WorldRulesMod.cfg().horseStrideDelaySeconds), (int) Math.floor(b.charges), WorldRulesMod.cfg().horseBoostCharges)));
        return;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    // ---------------------------------------------------------------- sugar cane

    private static Boost boost(AbstractHorse h, long nowMs) {
        var c = WorldRulesMod.cfg();
        Boost b = BOOSTS.computeIfAbsent(h.getUUID(), u -> new Boost());
        if (b.charges < 0) {
            b.charges = c.horseBoostCharges;
            b.chargesAt = nowMs;
        }
        double regen = (nowMs - b.chargesAt) / (c.horseBoostChargeRegenSeconds * 1000.0);
        b.charges = Math.min(c.horseBoostCharges, b.charges + Math.max(0, regen));
        b.chargesAt = nowMs;
        return b;
    }

    /** Returns true if a sugar cane was used. */
    public static boolean useSugarCane(ServerPlayer p, AbstractHorse h, ServerLevel level) {
        var c = WorldRulesMod.cfg();
        long now = level.getGameTime();
        Boost b = boost(h, System.currentTimeMillis());
        if (now - b.lastUse < c.horseBoostCooldownSeconds * 20) return false; // silent cooldown
        if (b.charges < 1) {
            Msg.actionBar(p, Msg.error("Your horse is too tired for more sugar cane. A boost comes back every "
                + c.horseBoostChargeRegenSeconds / 60 + " min."));
            return false;
        }
        b.charges -= 1;
        b.lastUse = now;
        b.speedUntil = now + c.horseBoostSeconds * 20L;
        h.removeEffect(MobEffects.SLOWNESS);
        h.addEffect(new MobEffectInstance(MobEffects.SPEED, c.horseBoostSeconds * 20, 0));
        Msg.actionBar(p, Msg.ok("Sugar cane: Speed for " + c.horseBoostSeconds + " s (" + (int) Math.floor(b.charges) + " boosts left)"));
        return true;
    }

    private static void tickBoosts(MinecraftServer server) {
        var c = WorldRulesMod.cfg();
        for (Iterator<Map.Entry<UUID, Boost>> it = BOOSTS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Boost b = e.getValue();
            if (b.speedUntil < 0) continue;
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getGameTime() < b.speedUntil) break;
                Entity ent = level.getEntity(e.getKey());
                b.speedUntil = -1;
                if (ent instanceof AbstractHorse h) {
                    int used = c.horseBoostCharges - (int) Math.floor(boost(h, System.currentTimeMillis()).charges);
                    h.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, (c.horseBoostSlownessBaseSeconds + c.horseBoostSlownessPerChargeSeconds * used) * 20, 0));
                }
                break;
            }
        }
    }

    // ---------------------------------------------------------------- riding

    private static void tick(MinecraftServer server) {
        var c = WorldRulesMod.cfg();
        ticks++;
        tickBoosts(server);
        Set<UUID> ridden = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!(p.getVehicle() instanceof AbstractHorse horse) || horse.getControllingPassenger() != p) continue;
            ridden.add(horse.getUUID());
            Ride r = RIDES.computeIfAbsent(horse.getUUID(), u -> new Ride());
            boolean pushing = p.getLastClientInput().forward();
            if (pushing) r.ramp += 1.0 / Math.max(1, c.horseRideUpSeconds * 20);
            else r.ramp -= 1.0 / Math.max(1, c.horseSlowDownSeconds * 20);
            r.ramp = Math.max(0, Math.min(1, r.ramp));
            if (!c.horseRideUp) r.ramp = 1;
            // Stride: only while pushing at full ride-up and actually moving; any let-up starts it over.
            boolean atTop = pushing && r.ramp >= 1 && horse.getDeltaMovement().horizontalDistance() > 0.05;
            r.fullTicks = atTop ? r.fullTicks + 1 : 0;
            double bonus = HorseSpeed.strideBonus(r.fullTicks, (int) (c.horseStrideDelaySeconds * 20), (int) (c.horseStrideRampSeconds * 20), strideOf(horse));
            setSpeed(horse, HorseSpeed.multiplier(Math.round(r.ramp * 20) / 20.0, c.horseStartSpeedFraction) * (1 + Math.round(bonus * 100) / 100.0));
        }
        for (Iterator<UUID> it = RIDES.keySet().iterator(); it.hasNext(); ) {
            UUID id = it.next();
            if (ridden.contains(id)) continue;
            it.remove();
            for (var level : server.getAllLevels()) {
                if (level.getEntity(id) instanceof AbstractHorse h) {
                    AttributeInstance a = h.getAttribute(Attributes.MOVEMENT_SPEED);
                    if (a != null) a.removeModifier(RAMP);
                }
            }
        }
        // Speedometer, four times a second.
        if (!c.speedometer || ticks % 5 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Entity vehicle = p.getVehicle();
            boolean show = vehicle instanceof AbstractHorse || vehicle instanceof AbstractMinecart || p.isFallFlying();
            if (!show) {
                LAST_POS.remove(p.getUUID());
                continue;
            }
            Entity tracked = vehicle != null ? vehicle : p;
            Vec3 now = tracked.position();
            Vec3 before = LAST_POS.put(p.getUUID(), now);
            if (before == null) continue;
            Vec3 d = now.subtract(before);
            double dist = vehicle instanceof AbstractHorse ? Math.sqrt(d.x * d.x + d.z * d.z) : d.length();
            double bps = dist / 0.25;
            if (bps > 200) continue; // teleport
            Msg.actionBar(p, Component.literal(String.format(java.util.Locale.ROOT, "%.1f b/s", bps)).withStyle(ChatFormatting.AQUA));
        }
    }

    /** Sets the ridden horse's speed multiplier (1 = its normal top speed). */
    private static void setSpeed(AbstractHorse horse, double multiplier) {
        AttributeInstance a = horse.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null) return;
        double amount = multiplier - 1.0;
        AttributeModifier current = a.getModifier(RAMP);
        if (Math.abs(amount) < 1e-9) {
            if (current != null) a.removeModifier(RAMP);
            return;
        }
        if (current != null && Math.abs(current.amount() - amount) < 1e-9) return;
        a.addOrUpdateTransientModifier(new AttributeModifier(RAMP, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
