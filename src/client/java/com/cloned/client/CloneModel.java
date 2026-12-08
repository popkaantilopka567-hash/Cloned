package com.cloned.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/** Модель игрока (классическая или slim) с внешним слоем скина. */
public class CloneModel extends HumanoidModel<HumanoidRenderState> {
	public static final ModelLayerLocation WIDE = new ModelLayerLocation(
		Identifier.fromNamespaceAndPath("cloned", "clone"), "wide");
	public static final ModelLayerLocation SLIM = new ModelLayerLocation(
		Identifier.fromNamespaceAndPath("cloned", "clone"), "slim");

	public CloneModel(ModelPart root) {
		super(root);
	}

	public static LayerDefinition createLayer(boolean slim) {
		MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
		PartDefinition root = mesh.getRoot();
		CubeDeformation outer = new CubeDeformation(0.25F);
		float aw = slim ? 3.0F : 4.0F;

		PartDefinition rightArm = root.addOrReplaceChild("right_arm",
			CubeListBuilder.create().texOffs(40, 16).addBox(slim ? -2.0F : -3.0F, -2.0F, -2.0F, aw, 12.0F, 4.0F),
			PartPose.offset(-5.0F, 2.0F, 0.0F));
		rightArm.addOrReplaceChild("right_sleeve",
			CubeListBuilder.create().texOffs(40, 32).addBox(slim ? -2.0F : -3.0F, -2.0F, -2.0F, aw, 12.0F, 4.0F, outer),
			PartPose.ZERO);

		PartDefinition leftArm = root.addOrReplaceChild("left_arm",
			CubeListBuilder.create().texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, aw, 12.0F, 4.0F),
			PartPose.offset(5.0F, 2.0F, 0.0F));
		leftArm.addOrReplaceChild("left_sleeve",
			CubeListBuilder.create().texOffs(48, 48).addBox(-1.0F, -2.0F, -2.0F, aw, 12.0F, 4.0F, outer),
			PartPose.ZERO);

		root.getChild("left_leg").addOrReplaceChild("left_pants",
			CubeListBuilder.create().texOffs(0, 48).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer),
			PartPose.ZERO);
		root.getChild("right_leg").addOrReplaceChild("right_pants",
			CubeListBuilder.create().texOffs(0, 32).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer),
			PartPose.ZERO);
		root.getChild("body").addOrReplaceChild("jacket",
			CubeListBuilder.create().texOffs(16, 32).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, outer),
			PartPose.ZERO);

		return LayerDefinition.create(mesh, 64, 64);
	}
}
