package net.algomc.worldrules.fabric;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.algomc.core.util.Msg;
import net.algomc.worldrules.logic.HorseSpeed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.Vec3;

/**
 * Horses: speed rolls skewed fast, a gradual ride-up instead of instant top speed, and an action-bar
 * speedometer for horses, minecarts and elytra gliding.
 */
final class Horses {
    private Horses() {}

    private static final String ROLLED = "algomc_speed_rolled";
    private static final Identifier RAMP = Identifier.fromNamespaceAndPath("algomc", "ride_up");
    private static final Random RANDOM = new Random();
    /** Ride-up progress per horse, 0..1. */
    private static final Map<UUID, Double> RAMPS = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static final Map<UUID, Double> LAST_SPEED = new HashMap<>();
    private static int ticks;

    static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Horse h) rollSpeed(h);
        });
        ServerTickEvents.END_SERVER_TICK.register(Horses::tick);
    }

    /** Natural horses get one skewed roll. Foals keep what they inherit from their (already skewed) parents. */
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

    private static void tick(MinecraftServer server) {
        var c = WorldRulesMod.cfg();
        ticks++;
        // Ride-up ramp.
        java.util.Set<UUID> ridden = new java.util.HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!(p.getVehicle() instanceof AbstractHorse horse) || horse.getControllingPassenger() != p) continue;
            ridden.add(horse.getUUID());
            double ramp = RAMPS.getOrDefault(horse.getUUID(), 0.0);
            Vec3 v = horse.getDeltaMovement();
            boolean pushing = p.getLastClientInput().forward();
            if (pushing) ramp += 1.0 / Math.max(1, c.horseRideUpSeconds * 20);
            else ramp -= 1.0 / Math.max(1, c.horseSlowDownSeconds * 20);
            ramp = Math.max(0, Math.min(1, ramp));
            RAMPS.put(horse.getUUID(), ramp);
            setRamp(horse, c.horseRideUp ? ramp : 1.0, c.horseStartSpeedFraction);
        }
        for (Iterator<UUID> it = RAMPS.keySet().iterator(); it.hasNext(); ) {
            UUID id = it.next();
            if (!ridden.contains(id)) {
                it.remove();
                for (var level : server.getAllLevels()) {
                    Entity e = level.getEntity(id);
                    if (e instanceof AbstractHorse h) {
                        AttributeInstance a = h.getAttribute(Attributes.MOVEMENT_SPEED);
                        if (a != null) a.removeModifier(RAMP);
                    }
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
                LAST_SPEED.remove(p.getUUID());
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
            Double prev = LAST_SPEED.put(p.getUUID(), bps);
            double accel = prev == null ? 0 : (bps - prev) / 0.25;
            Component line = Component.literal(String.format("%.1f b/s", bps)).withStyle(ChatFormatting.AQUA)
                .append(Component.literal(String.format("  %+.1f b/s\u00b2", accel))
                    .withStyle(accel > 0.05 ? ChatFormatting.GREEN : accel < -0.05 ? ChatFormatting.RED : ChatFormatting.GRAY));
            Msg.actionBar(p, line);
        }
    }

    private static void setRamp(AbstractHorse horse, double ramp, double startFraction) {
        AttributeInstance a = horse.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null) return;
        // Steps of 5% keep attribute updates to a handful per second.
        double step = Math.round(ramp * 20) / 20.0;
        double amount = HorseSpeed.multiplier(step, startFraction) - 1.0;
        AttributeModifier current = a.getModifier(RAMP);
        if (amount >= -1e-9) {
            if (current != null) a.removeModifier(RAMP);
            return;
        }
        if (current != null && Math.abs(current.amount() - amount) < 1e-9) return;
        a.addOrUpdateTransientModifier(new AttributeModifier(RAMP, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
