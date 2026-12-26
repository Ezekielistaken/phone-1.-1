package dev.phonemod.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

public class PhoneConfig {
    public boolean leftHand = false;
    public boolean clock24h = false;
    public int wallpaper = 0;
    public String serverUrl = "ws://localhost:8765";
    public boolean notifications = true, sounds = true, dnd = false;
    public float scale = 1.0f;
    public float offsetX = 0, offsetY = 0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PhoneConfig instance = new PhoneConfig();

    public static PhoneConfig get() { return instance; }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("phonemod.json");
    }

    public static void load() {
        if (!Files.exists(file())) return;
        try {
            PhoneConfig read = GSON.fromJson(Files.readString(file()), PhoneConfig.class);
            if (read != null) instance = read;
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("phonemod").warn("Could not read config, using defaults", e);
        }
    }

    public static void save() {
        try {
            Files.writeString(file(), GSON.toJson(instance));
        } catch (IOException e) {
            LoggerFactory.getLogger("phonemod").warn("Could not save config", e);
        }
    }
}
