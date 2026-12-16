package net.algomc.core.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConfigManagerTest {
    public static final class Sample {
        public int a = 1;
        public String b = "x";
    }

    @Test
    void fillsMissingKeysAndReloads() throws Exception {
        Path dir = Files.createTempDirectory("cfg");
        ConfigManager.setDirectory(dir);
        Files.writeString(dir.resolve("sample.json"), "{\"a\": 5}");
        ConfigHandle<Sample> h = ConfigManager.register("sample", Sample.class, Sample::new);
        assertEquals(5, h.get().a);
        assertEquals("x", h.get().b);
        assertTrue(Files.readString(dir.resolve("sample.json")).contains("\"b\""));
        Files.writeString(dir.resolve("sample.json"), "{\"a\": 9, \"b\": \"y\"}");
        assertTrue(ConfigManager.reloadAll().isEmpty());
        assertEquals(9, h.get().a);
        assertEquals("y", h.get().b);
    }
}
