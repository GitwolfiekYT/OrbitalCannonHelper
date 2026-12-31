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
    public static int dogCount = 40;
    public static int activationKey = 71;

    private OCHConfig() {}

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                Data data = GSON.fromJson(Files.readString(FILE), Data.class);
                if (data != null) {
                    dogCount = Math.max(1, Math.min(100, data.dogCount));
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
            Files.writeString(FILE, GSON.toJson(new Data(dogCount, activationKey)));
        } catch (Exception exception) {
            OCH.LOGGER.error("Could not save OCH config.", exception);
        }
    }

    private record Data(int dogCount, int activationKey) {}
}
