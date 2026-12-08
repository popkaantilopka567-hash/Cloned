package com.cloned;

import com.cloned.entity.CloneEntity;
import com.mojang.brigadier.Command;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.AABB;

public class ClonedMod implements ModInitializer {
	public static final String MOD_ID = "cloned";

	/** Через сколько тиков клон возвращается после гибели (5 минут). */
	private static final long RESPAWN_TICKS = 6000L;
	private static final Map<String, Long> RESPAWN_AT = new HashMap<>();

	public static final ResourceKey<EntityType<?>> CLONE_KEY = ResourceKey.create(
		Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "clone"));

	public static final EntityType<CloneEntity> CLONE = Registry.register(
		BuiltInRegistries.ENTITY_TYPE,
		CLONE_KEY,
		EntityType.Builder.of(CloneEntity::new, MobCategory.CREATURE)
			.sized(0.6F, 1.8F)
			.eyeHeight(1.62F)
			.clientTrackingRange(10)
			.build(CLONE_KEY));

	@Override
	public void onInitialize() {
		FabricDefaultAttributeRegistry.register(CLONE, CloneEntity.createAttributes());

		// Игрок говорит рядом с клоном, клон повторяет его слова.
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
			String text = message.signedContent();
			if (text == null) {
				return;
			}
			text = text.strip();
			if (text.isEmpty()) {
				return;
			}
			if (text.length() > 120) {
				text = text.substring(0, 120);
			}
			String owner = sender.getUUID().toString();
			ServerLevel level = (ServerLevel) sender.level();
			AABB box = sender.getBoundingBox().inflate(24.0);
			for (CloneEntity clone : level.getEntitiesOfClass(CloneEntity.class, box)) {
				if (clone.isAlive() && owner.equals(clone.getOwnerString())) {
					clone.echo(text);
				}
			}
		});

		// Следим, чтобы у каждого игрока был ровно один клон.
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 100 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive()) {
					ensureClone(server, player, false);
				}
			}
		});

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			dispatcher.register(Commands.literal("cloned")
				.then(Commands.literal("call").executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					ensureClone(ctx.getSource().getServer(), player, true);
					ctx.getSource().sendSuccess(() -> Component.literal("Клон рядом с тобой"), false);
					return Command.SINGLE_SUCCESS;
				}))));
	}

	public static void scheduleRespawn(String ownerUuid, long gameTime) {
		RESPAWN_AT.put(ownerUuid, gameTime + RESPAWN_TICKS);
	}

	/**
	 * Гарантирует одного клона для игрока в его мире.
	 * force = true: игнорировать задержку возрождения и подтянуть клона к игроку.
	 */
	public static void ensureClone(MinecraftServer server, ServerPlayer player, boolean force) {
		String owner = player.getUUID().toString();
		ServerLevel playerLevel = (ServerLevel) player.level();
		CloneEntity found = null;

		for (ServerLevel level : server.getAllLevels()) {
			for (Entity e : level.getAllEntities()) {
				if (e instanceof CloneEntity c && c.isAlive() && owner.equals(c.getOwnerString())) {
					if (level != playerLevel || found != null) {
						// В другом измерении или дубликат: убираем.
						c.discard();
					} else {
						found = c;
					}
				}
			}
		}

		if (found != null) {
			if (force) {
				found.teleportNear(player);
			}
			return;
		}

		Long respawnAt = RESPAWN_AT.get(owner);
		if (!force && respawnAt != null && playerLevel.getGameTime() < respawnAt) {
			return;
		}
		RESPAWN_AT.remove(owner);

		CloneEntity clone = CLONE.spawn(playerLevel, player.blockPosition(), EntitySpawnReason.COMMAND);
		if (clone != null) {
			clone.setOwner(player);
			clone.equipStarter();
		}
	}
}
