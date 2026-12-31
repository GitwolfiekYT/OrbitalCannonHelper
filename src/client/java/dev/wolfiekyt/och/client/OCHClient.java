package dev.wolfiekyt.och.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.wolfiekyt.och.OCH;
import dev.wolfiekyt.och.client.config.OCHConfig;
import dev.wolfiekyt.och.client.gui.OCHScreen;
import dev.wolfiekyt.och.client.logic.OrbitalDogCannonController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public final class OCHClient implements ClientModInitializer {
    public static KeyBinding activateKey;
    public static final OrbitalDogCannonController CONTROLLER = new OrbitalDogCannonController();
    private static boolean menuOpenRequested;

    @Override
    public void onInitializeClient() {
        OCHConfig.load();
        activateKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.och.activate",
                InputUtil.Type.KEYSYM,
                OCHConfig.activationKey,
                KeyBinding.Category.create(net.minecraft.util.Identifier.of(OCH.MOD_ID, "general"))
        ));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(literal("och")
                        .executes(context -> openMenu())
                        .then(argument("cannon", StringArgumentType.word())
                                .suggests((context, builder) ->
                                        CommandSource.suggestMatching(new String[]{"orbitaldogcannon"}, builder))
                                .executes(context -> {
                                    String cannon = StringArgumentType.getString(context, "cannon");
                                    if (!cannon.equalsIgnoreCase("orbitaldogcannon")) {
                                        context.getSource().sendFeedback(Text.literal(
                                                "§cUnknown cannon. Available: orbitaldogcannon"));
                                        return 0;
                                    }
                                    return openMenu();
                                }))));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Client commands are dispatched from ChatScreen. Defer opening until
            // Minecraft has finished closing that screen, otherwise ChatScreen can
            // immediately replace the requested menu with null.
            if (menuOpenRequested && client.currentScreen == null) {
                menuOpenRequested = false;
                client.setScreen(new OCHScreen());
            }

            while (activateKey.wasPressed()) {
                if (client.currentScreen == null) CONTROLLER.start(client, OCHConfig.dogCount);
            }
            CONTROLLER.tick(client);
        });
    }

    private static int openMenu() {
        menuOpenRequested = true;
        return 1;
    }

    public static void updateActivationKey(int keyCode) {
        OCHConfig.activationKey = keyCode;
        activateKey.setBoundKey(InputUtil.Type.KEYSYM.createFromCode(keyCode));
        KeyBinding.updateKeysByCode();
        MinecraftClient.getInstance().options.write();
        OCHConfig.save();
    }
}
