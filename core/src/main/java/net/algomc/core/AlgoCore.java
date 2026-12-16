package net.algomc.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.util.Msg;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AlgoCore implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("algomc");
    private static final List<Runnable> SAVERS = new ArrayList<>();
    private static MinecraftServer server;
    private static int tickCounter;

    /** Modules register a save hook; it runs every autosave interval and on shutdown. */
    public static void registerSaver(Runnable saver) {
        SAVERS.add(saver);
    }

    public static MinecraftServer server() {
        return server;
    }

    /** world/algomc folder, where every module keeps its data. */
    public static Path dataDir() {
        return server.getWorldPath(LevelResource.ROOT).resolve("algomc");
    }

    public static void saveAll() {
        for (Runnable r : SAVERS) {
            try {
                r.run();
            } catch (RuntimeException e) {
                LOG.error("AlgoMC save hook failed", e);
            }
        }
    }

    @Override
    public void onInitialize() {
        ConfigManager.setDirectory(FabricLoader.getInstance().getConfigDir().resolve("algomc"));
        ServerLifecycleEvents.SERVER_STARTING.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            if (Boolean.getBoolean("algomc.mixinAudit")) {
                // Loads every mixin target so a broken injection fails now instead of mid-game.
                org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit();
                LOG.info("AlgoMC mixin audit finished");
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            saveAll();
            server = null;
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (++tickCounter % (20 * 60) == 0) {
                saveAll();
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
            Commands.literal("algomc")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("reload").executes(c -> {
                    List<String> errors = ConfigManager.reloadAll();
                    if (errors.isEmpty()) {
                        c.getSource().sendSuccess(() -> Msg.ok("Reloaded " + ConfigManager.names().size() + " AlgoMC configs."), true);
                    } else {
                        for (String e : errors) {
                            c.getSource().sendFailure(Msg.error("Config error: " + e));
                        }
                    }
                    return errors.isEmpty() ? 1 : 0;
                }))
                .then(Commands.literal("save").executes(c -> {
                    saveAll();
                    c.getSource().sendSuccess(() -> Msg.ok("AlgoMC data saved."), true);
                    return 1;
                }))
        ));
    }
}
