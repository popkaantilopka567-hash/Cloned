package com.cloned.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Скин клона: скин игрока, у которого инвертированы цвета (RGB), альфа не трогается.
 * Скин берётся с сервера сессий Mojang по UUID игрока. Если сети нет (оффлайн), берётся Стив.
 */
public final class CloneSkin {
	public static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath("cloned", "skin/clone");

	private static boolean prepared;
	private static boolean slim;

	private CloneSkin() {
	}

	public static boolean isSlim() {
		return slim;
	}

	public static synchronized void prepare() {
		if (prepared) {
			return;
		}
		prepared = true;

		NativeImage image = null;
		try {
			UUID uuid = Minecraft.getInstance().getUser().getProfileId();
			image = downloadSkin(uuid);
		} catch (Throwable ignored) {
			// падаем на запасной скин
		}

		if (image == null) {
			slim = false;
			image = loadDefault();
		}

		if (image.getHeight() == 32) {
			image = upgradeLegacy(image);
		}

		invert(image);

		DynamicTexture texture = new DynamicTexture(() -> "cloned_clone_skin", image);
		Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
	}

	private static NativeImage downloadSkin(UUID uuid) throws Exception {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
		String id = uuid.toString().replace("-", "");
		HttpRequest req = HttpRequest.newBuilder(
			URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id))
			.timeout(Duration.ofSeconds(3)).GET().build();
		HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
		if (resp.statusCode() != 200) {
			return null;
		}

		JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
		JsonArray props = root.getAsJsonArray("properties");
		for (JsonElement el : props) {
			JsonObject prop = el.getAsJsonObject();
			if (!"textures".equals(prop.get("name").getAsString())) {
				continue;
			}
			String json = new String(Base64.getDecoder().decode(prop.get("value").getAsString()));
			JsonObject skin = JsonParser.parseString(json).getAsJsonObject()
				.getAsJsonObject("textures").getAsJsonObject("SKIN");
			if (skin == null) {
				return null;
			}
			String url = skin.get("url").getAsString();
			if (skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")) {
				slim = "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
			}
			HttpRequest png = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(3)).GET().build();
			HttpResponse<InputStream> pngResp = client.send(png, HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream in = pngResp.body()) {
				return NativeImage.read(in);
			}
		}
		return null;
	}

	private static NativeImage loadDefault() {
		try {
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(
				Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png"));
			if (res.isPresent()) {
				try (InputStream in = res.get().open()) {
					return NativeImage.read(in);
				}
			}
		} catch (Throwable ignored) {
			// ниже пустая текстура
		}
		return new NativeImage(64, 64, true);
	}

	/** Преобразует старый скин 64x32 в формат 64x64 (по схеме ванильного загрузчика). */
	private static NativeImage upgradeLegacy(NativeImage old) {
		NativeImage img = new NativeImage(64, 64, true);
		for (int y = 0; y < 32; y++) {
			for (int x = 0; x < 64; x++) {
				img.setPixel(x, y, old.getPixel(x, y));
			}
		}
		old.close();

		copyRect(img, 4, 16, 16, 32, 4, 4);
		copyRect(img, 8, 16, 16, 32, 4, 4);
		copyRect(img, 0, 20, 24, 32, 4, 12);
		copyRect(img, 4, 20, 16, 32, 4, 12);
		copyRect(img, 8, 20, 8, 32, 4, 12);
		copyRect(img, 12, 20, 16, 32, 4, 12);
		copyRect(img, 44, 16, -8, 32, 4, 4);
		copyRect(img, 48, 16, -8, 32, 4, 4);
		copyRect(img, 40, 20, 0, 32, 4, 12);
		copyRect(img, 44, 20, -8, 32, 4, 12);
		copyRect(img, 48, 20, -16, 32, 4, 12);
		copyRect(img, 52, 20, -8, 32, 4, 12);
		return img;
	}

	/** Копирует прямоугольник со смещением и отражением по X. */
	private static void copyRect(NativeImage img, int x, int y, int xOff, int yOff, int w, int h) {
		for (int dy = 0; dy < h; dy++) {
			for (int dx = 0; dx < w; dx++) {
				int px = img.getPixel(x + dx, y + dy);
				img.setPixel(x + xOff + (w - 1 - dx), y + yOff + dy, px);
			}
		}
	}

	/** Инверсия цветов: переворачиваем младшие 24 бита (RGB), старший байт (альфа) остаётся. */
	private static void invert(NativeImage img) {
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int p = img.getPixel(x, y);
				img.setPixel(x, y, p ^ 0x00FFFFFF);
			}
		}
	}
}
