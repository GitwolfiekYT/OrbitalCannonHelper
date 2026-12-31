package dev.wolfiekyt.och.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.wolfiekyt.och.OCH;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public final class OCHConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("och.json");
    public static int auraRadius = 6;
    public static int activationKey = 71;

    private OCHConfig() {}

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                Data data = GSON.fromJson(Files.readString(FILE), Data.class);
                if (data != null) {
                    auraRadius = data.auraRadius >= 2 && data.auraRadius <= 12
                            ? data.auraRadius : 6;
                    activationKey = data.activationKey > 0 ? data.activationKey : 71;
                }
            } else save();
        } catch (Exception exception) {
            OCH.LOGGER.warn("Could not load OCH config; using defaults.", exception);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(new Data(auraRadius, activationKey)));
        } catch (Exception exception) {
            OCH.LOGGER.error("Could not save OCH config.", exception);
        }
    }

    private record Data(int auraRadius, int activationKey) {}
}
