package com.cloned.client;

import com.cloned.entity.CloneEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class CloneRenderer extends HumanoidMobRenderer<CloneEntity, HumanoidRenderState, CloneModel> {

	public CloneRenderer(EntityRendererProvider.Context context) {
		super(context, createModel(context), 0.5F);
	}

	private static CloneModel createModel(EntityRendererProvider.Context context) {
		CloneSkin.prepare();
		return new CloneModel(context.bakeLayer(CloneSkin.isSlim() ? CloneModel.SLIM : CloneModel.WIDE));
	}

	@Override
	public HumanoidRenderState createRenderState() {
		return new HumanoidRenderState();
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return CloneSkin.TEXTURE_ID;
	}
}
