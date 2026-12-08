package com.cloned.client;

import com.cloned.entity.CloneEntity;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Субтитры клона над хотбаром: тёмный полупрозрачный прямоугольник и эффект печати. */
public final class CloneSubtitleHud {
	private static final int CHAR_MS = 35;
	private static final int HOLD_MS = 3500;
	private static final int FADE_MS = 400;
	private static final int WRAP = 48;

	private static int lastEntityId = -1;
	private static int lastSeq = 0;
	private static long startMs = 0;
	private static String text = "";

	private CloneSubtitleHud() {
	}

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
			Identifier.fromNamespaceAndPath("cloned", "subtitles"), CloneSubtitleHud::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}

		String me = mc.player.getUUID().toString();
		CloneEntity clone = null;
		for (CloneEntity c : mc.level.getEntitiesOfClass(CloneEntity.class,
			mc.player.getBoundingBox().inflate(64.0))) {
			if (me.equals(c.getOwnerString())) {
				clone = c;
				break;
			}
		}
		if (clone == null) {
			return;
		}

		int seq = clone.getSaySeq();
		if (clone.getId() != lastEntityId) {
			lastEntityId = clone.getId();
			lastSeq = seq; // не показываем старую реплику при входе в мир
		} else if (seq != lastSeq) {
			lastSeq = seq;
			text = clone.getSayText();
			startMs = System.currentTimeMillis();
		}
		if (text.isEmpty()) {
			return;
		}

		long elapsed = System.currentTimeMillis() - startMs;
		long typeMs = (long) text.length() * CHAR_MS;
		long total = typeMs + HOLD_MS + FADE_MS;
		if (elapsed > total) {
			return;
		}

		float alpha = 1.0F;
		long fadeStart = typeMs + HOLD_MS;
		if (elapsed > fadeStart) {
			alpha = 1.0F - (elapsed - fadeStart) / (float) FADE_MS;
		}
		int a = Math.max(4, (int) (255 * alpha));

		int shown = (int) Math.min(text.length(), elapsed / CHAR_MS);
		List<String> full = wrap(text);
		Font font = mc.font;

		int lineH = font.lineHeight + 2;
		int boxW = font.width("Клон: ") ;
		int maxLine = 0;
		for (String l : full) {
			maxLine = Math.max(maxLine, font.width(l));
		}
		boxW += maxLine;
		int boxH = full.size() * lineH;

		int x = (g.guiWidth() - boxW) / 2;
		int y = g.guiHeight() - 82 - boxH;

		int bg = ((int) (170 * alpha) << 24) | 0x101010;
		g.fill(x - 6, y - 4, x + boxW + 6, y + boxH + 2, bg);

		int nameColor = (a << 24) | 0x7FD4FF;
		int textColor = (a << 24) | 0xFFFFFF;
		int nameW = font.width("Клон: ");

		int remaining = shown;
		for (int i = 0; i < full.size(); i++) {
			String line = full.get(i);
			int n = Math.min(line.length(), Math.max(0, remaining));
			remaining -= line.length();
			int ly = y + i * lineH;
			if (i == 0) {
				g.text(font, Component.literal("Клон: "), x, ly, nameColor);
			}
			if (n > 0) {
				g.text(font, Component.literal(line.substring(0, n)), x + nameW, ly, textColor);
			}
		}
	}

	private static List<String> wrap(String s) {
		List<String> lines = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : s.split(" ")) {
			if (cur.length() > 0 && cur.length() + 1 + word.length() > WRAP) {
				lines.add(cur.toString());
				cur.setLength(0);
			}
			if (cur.length() > 0) {
				cur.append(' ');
			}
			cur.append(word);
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}
}
