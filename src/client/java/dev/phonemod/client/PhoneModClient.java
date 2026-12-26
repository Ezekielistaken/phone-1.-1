package dev.phonemod.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.phonemod.client.config.PhoneConfig;
import dev.phonemod.client.net.PhoneNet;
import dev.phonemod.client.ui.PhoneScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class PhoneModClient implements ClientModInitializer {
    public static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        PhoneConfig.load();
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("phonemod", "main"));
        openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.phonemod.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            PhoneNet.tick();
            while (openKey.consumeClick()) {
                if (mc.player != null && mc.screen == null) mc.setScreen(new PhoneScreen());
            }
            // Lower the arm if something else (death, disconnect) replaced the screen.
            if (!(mc.screen instanceof PhoneScreen)) PhoneState.reset();
        });
    }
}
