package dev.wolfiekyt.och.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.wolfiekyt.och.client.gui.OCHScreen;

public final class OCHModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> new OCHScreen();
    }
}
