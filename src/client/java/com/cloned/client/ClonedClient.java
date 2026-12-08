package com.cloned.client;

import com.cloned.ClonedMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class ClonedClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityModelLayerRegistry.registerModelLayer(CloneModel.WIDE, () -> CloneModel.createLayer(false));
		EntityModelLayerRegistry.registerModelLayer(CloneModel.SLIM, () -> CloneModel.createLayer(true));
		EntityRendererRegistry.register(ClonedMod.CLONE, CloneRenderer::new);
		CloneSubtitleHud.register();
	}
}
