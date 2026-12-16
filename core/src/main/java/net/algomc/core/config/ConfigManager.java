package net.algomc.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plain-Java config loader. Each module registers a POJO config class; values live in
 * config/algomc/&lt;name&gt;.json and can be reloaded at runtime with /algomc reload.
 * Missing keys are filled in from the defaults and written back so the file always lists every option.
 */
public final class ConfigManager {
    private static final Logger LOG = LoggerFactory.getLogger("algomc-config");
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();
    private static final Map<String, ConfigHandle<?>> HANDLES = new LinkedHashMap<>();
    private static Path directory = Path.of("config", "algomc");

    private ConfigManager() {}

    public static void setDirectory(Path dir) {
        directory = dir;
    }

    public static synchronized <T> ConfigHandle<T> register(String name, Class<T> type, Supplier<T> defaults) {
        ConfigHandle<T> handle = new ConfigHandle<>(name, type, defaults);
        HANDLES.put(name, handle);
        String error = load(handle);
        if (error != null) {
            LOG.error("Config {} failed to load, using defaults: {}", name, error);
        }
        return handle;
    }

    /** Reloads every registered config. Returns a list of error messages (empty when all loaded). */
    public static synchronized List<String> reloadAll() {
        List<String> errors = new ArrayList<>();
        for (ConfigHandle<?> handle : HANDLES.values()) {
            String error = load(handle);
            if (error != null) {
                errors.add(handle.name() + ": " + error);
            }
        }
        return errors;
    }

    public static synchronized List<String> names() {
        return new ArrayList<>(HANDLES.keySet());
    }

    private static <T> String load(ConfigHandle<T> handle) {
        Path file = directory.resolve(handle.name() + ".json");
        T defaults = handle.defaults().get();
        try {
            Files.createDirectories(directory);
            T value;
            if (Files.exists(file)) {
                JsonElement onDisk = JsonParser.parseString(Files.readString(file));
                JsonElement merged = merge(GSON.toJsonTree(defaults), onDisk);
                value = GSON.fromJson(merged, handle.type());
                if (!merged.equals(onDisk)) {
                    Files.writeString(file, GSON.toJson(merged));
                }
            } else {
                value = defaults;
                Files.writeString(file, GSON.toJson(defaults));
            }
            handle.set(value);
            return null;
        } catch (IOException | RuntimeException e) {
            if (handle.getOrNull() == null) {
                handle.set(defaults);
            }
            return e.getMessage();
        }
    }

    /** Overlays user values on defaults: objects merge key by key, everything else is taken from the user file. */
    static JsonElement merge(JsonElement defaults, JsonElement user) {
        if (defaults instanceof JsonObject d && user instanceof JsonObject u) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> e : d.entrySet()) {
                out.add(e.getKey(), u.has(e.getKey()) ? merge(e.getValue(), u.get(e.getKey())) : e.getValue());
            }
            for (Map.Entry<String, JsonElement> e : u.entrySet()) {
                if (!out.has(e.getKey())) {
                    out.add(e.getKey(), e.getValue());
                }
            }
            return out;
        }
        return user == null || user.isJsonNull() ? defaults : user;
    }
}
