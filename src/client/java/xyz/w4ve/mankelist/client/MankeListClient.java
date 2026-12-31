package xyz.w4ve.mankelist.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;

import org.lwjgl.glfw.GLFW;

import xyz.w4ve.mankelist.MaterialListPayload;

/**
 * Client side: receives the lists from the server, draws the HUD and registers
 * the keys (J = toggle HUD, Shift+J = open the config, K = cycle the focused
 * list, Shift+K = open the checklist; the config and the checklist also have
 * keys of their own, unbound by default).
 */
public class MankeListClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		MankeListConfig.load();

		ClientPlayNetworking.registerGlobalReceiver(MaterialListPayload.TYPE, (payload, context) ->
				context.client().execute(() -> ClientListState.setList(payload)));
		// v2 (server 0.5+): all active lists; the server picks one of the two
		// channels based on what the client registers
		ClientPlayNetworking.registerGlobalReceiver(xyz.w4ve.mankelist.MaterialListsPayload.TYPE, (payload, context) ->
				context.client().execute(() -> ClientListState.setLists(payload.lists())));

		// /ml open (WaveMatica's Materials button): the lists already arrived on
		// this same connection, focus that one and open the checklist
		ClientPlayNetworking.registerGlobalReceiver(xyz.w4ve.mankelist.OpenListPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					if (payload.listName().isEmpty()) { // plain /ml: the menu
						context.client().setScreen(new MenuScreen(null));
						return;
					}
					ClientListState.focusOn(payload.listName());
					Screen current = context.client().screen;
					context.client().setScreen(new ChecklistScreen(current instanceof ChecklistScreen ? null : current));
				}));

		// No stale list left behind after disconnecting
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(ClientListState::clear));

		ClientPlayNetworking.registerGlobalReceiver(xyz.w4ve.mankelist.ListInfoPayload.TYPE, (payload, context) ->
				context.client().execute(() -> ClientListState.setInfo(payload)));

		KeyMapping toggleHud = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.mankelist.toggle_hud", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_J, "key.categories.mankelist"));
		KeyMapping cycleList = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.mankelist.cycle_list", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_K, "key.categories.mankelist"));
		KeyMapping openConfig = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.mankelist.open_config", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_UNKNOWN, "key.categories.mankelist"));
		KeyMapping openChecklist = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.mankelist.open_checklist", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_UNKNOWN, "key.categories.mankelist"));

		KeyMapping openMenu = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.mankelist.open_menu", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_UNKNOWN, "key.categories.mankelist"));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (toggleHud.consumeClick()) {
				if (Screen.hasShiftDown()) {
					// Shift+J opens the settings (no Mod Menu needed);
					// plain J just toggles the HUD.
					if (client.screen == null) {
						client.setScreen(new ConfigScreen(null));
					}
					continue;
				}
				MankeListConfig cfg = MankeListConfig.get();
				cfg.hudEnabled = !cfg.hudEnabled;
				cfg.save();
			}
			while (cycleList.consumeClick()) {
				if (Screen.hasShiftDown()) {
					// Shift+K opens the checklist; plain K cycles the focused list
					if (client.screen == null) {
						client.setScreen(new ChecklistScreen(null));
					}
					continue;
				}
				ClientListState.cycleFocus();
			}
			while (openMenu.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new MenuScreen(null));
				}
			}
			while (openChecklist.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new ChecklistScreen(null));
				}
			}
			while (openConfig.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new ConfigScreen(null));
				}
			}
		});

		HudRenderCallback.EVENT.register((guiGraphics, deltaTracker) -> HudRenderer.render(guiGraphics));
	}
}
