package net.algomc.combat.fabric;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.algomc.core.AlgoCore;
import net.algomc.core.data.JsonFiles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;

/** Body copies left behind on logout. Killing one counts as killing the player. */
public final class LogoutCopies {
    public static final String TAG = "algomc_logout_copy";

    private static final Map<UUID, Copy> COPIES = new HashMap<>();
    private static final Map<UUID, UUID> BY_ENTITY = new HashMap<>();
    private static Set<UUID> pendingDeaths = new HashSet<>();

    private LogoutCopies() {}

    private static final class Copy {
        UUID player;
        String name;
        Mannequin entity;
        long expiresAt;
        List<ItemStack> items = new ArrayList<>();
    }

    private static Path file() {
        return AlgoCore.dataDir().resolve("combat-pending-deaths.json");
    }

    static void load() {
        COPIES.clear();
        BY_ENTITY.clear();
        UUID[] arr = JsonFiles.read(file(), UUID[].class, new UUID[0]);
        pendingDeaths = new HashSet<>(List.of(arr));
    }

    private static void savePending() {
        JsonFiles.write(file(), pendingDeaths.toArray(new UUID[0]));
    }

    public static boolean isCopy(Entity e) {
        return e instanceof Mannequin && e.entityTags().contains(TAG);
    }

    static void spawn(ServerPlayer player, long durationMillis) {
        ServerLevel level = player.level();
        Mannequin m = new Mannequin(EntityTypes.MANNEQUIN, level);
        m.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        m.setComponent(DataComponents.PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
        m.setCustomName(Component.literal(player.getGameProfile().name() + " (logged out)").withStyle(ChatFormatting.GRAY));
        m.setCustomNameVisible(true);
        m.addTag(TAG);
        var maxHealth = m.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(player.getMaxHealth());
        m.setHealth(player.getHealth());
        for (MobEffectInstance e : player.getActiveEffects()) {
            m.addEffect(new MobEffectInstance(e));
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            m.setItemSlot(slot, player.getItemBySlot(slot).copy());
        }
        Copy c = new Copy();
        c.player = player.getUUID();
        c.name = player.getGameProfile().name();
        c.entity = m;
        c.expiresAt = System.currentTimeMillis() + durationMillis;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) c.items.add(s.copy());
        }
        level.addFreshEntity(m);
        COPIES.put(c.player, c);
        BY_ENTITY.put(m.getUUID(), c.player);
    }

    /** Called when a copy is about to die: drop the player's items and remember to kill them on login. */
    static void onCopyDeath(Mannequin m, DamageSource source) {
        UUID player = BY_ENTITY.remove(m.getUUID());
        Copy c = player == null ? null : COPIES.remove(player);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            m.setItemSlot(slot, ItemStack.EMPTY);
        }
        if (c == null) return;
        ServerLevel level = (ServerLevel) m.level();
        for (ItemStack s : c.items) {
            m.spawnAtLocation(level, s);
        }
        pendingDeaths.add(c.player);
        savePending();
        level.getServer().getPlayerList().broadcastSystemMessage(source.getLocalizedDeathMessage(m), false);
        CombatEvents.COPY_KILLED.invoker().onCopyKilled(c.player, c.name, level, m.position(), source, c.items);
    }

    /** On join: replace a living copy, or finish off a player whose copy was killed. */
    static void onJoin(ServerPlayer player) {
        UUID id = player.getUUID();
        if (pendingDeaths.remove(id)) {
            savePending();
            player.getInventory().clearContent();
            player.setExperienceLevels(0);
            player.setExperiencePoints(0);
            player.sendSystemMessage(Component.literal("Your body was killed while you were logged out.").withStyle(ChatFormatting.RED));
            player.kill(player.level());
            return;
        }
        Copy c = COPIES.remove(id);
        if (c == null) return;
        BY_ENTITY.remove(c.entity.getUUID());
        Mannequin m = c.entity;
        if (m.isAlive()) {
            if (m.level() == player.level()) {
                player.teleportTo(m.getX(), m.getY(), m.getZ());
            }
            player.setHealth(Math.min(player.getMaxHealth(), m.getHealth()));
            player.removeAllEffects();
            for (MobEffectInstance e : m.getActiveEffects()) {
                player.addEffect(new MobEffectInstance(e));
            }
            m.discard();
        }
    }

    static void tick(long now) {
        Iterator<Copy> it = COPIES.values().iterator();
        while (it.hasNext()) {
            Copy c = it.next();
            if (!c.entity.isAlive() || now >= c.expiresAt) {
                if (c.entity.isAlive()) c.entity.discard();
                BY_ENTITY.remove(c.entity.getUUID());
                it.remove();
            }
        }
    }

    static void removeAll() {
        for (Copy c : COPIES.values()) {
            c.entity.discard();
        }
        COPIES.clear();
        BY_ENTITY.clear();
    }

    /** The player a living copy stands in for, or null. */
    public static UUID ownerOf(Entity e) {
        return BY_ENTITY.get(e.getUUID());
    }

    static boolean isActive(Entity e) {
        return BY_ENTITY.containsKey(e.getUUID());
    }

}
