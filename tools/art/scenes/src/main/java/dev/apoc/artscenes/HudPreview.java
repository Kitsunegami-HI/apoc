package dev.apoc.artscenes;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.Reader;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/**
 * Draws the body-HUD sample as apoc-medical's BodyHud lays it out (figure top left, the wound list beside it in the
 * game's font, a progress bar under the crosshair), from the pieces the sample pack provides. Only for the screenshot;
 * apoc-medical's own HUD is not loaded here.
 */
@EventBusSubscriber(modid = ArtScenesMod.MODID, value = Dist.CLIENT)
public final class HudPreview {
    private static final ResourceLocation MOCK = ArtScenesMod.id("textures/gui/hud_mock.png");
    private static final ResourceLocation BAR = ArtScenesMod.id("textures/gui/bar.png");
    private static final ResourceLocation COLOURS = ArtScenesMod.id("hud_colours.json");

    private HudPreview() {}

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ArtScenesMod.id("hud_preview"), HudPreview::render);
    }

    private static int colour(JsonObject c, String key, int fallback) {
        return 0xFF000000 | (c != null && c.has(key) ? c.get(key).getAsInt() : fallback);
    }

    private static JsonObject colours() {
        Optional<Resource> r = Minecraft.getInstance().getResourceManager().getResource(COLOURS);
        if (r.isEmpty()) return null;
        try (Reader reader = r.get().openAsReader()) {
            return GsonHelper.parse(reader);
        } catch (Exception e) {
            return null;
        }
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        if (!Scenes.hud) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        JsonObject c = colours();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(MOCK, 4, 4, 0, 0, 28, 50, 28, 50);
        // The wound list, as BodyHud writes it: glyph, name, count; treated wounds grey.
        String[][] lines = {
                {"bleed", "轻出血 ×2"}, {"fracture", "骨折 ×1"}, {"burn", "烧伤 ×1"}, {"pain", "疼痛"},
        };
        int x = 36, y = 7;
        for (String[] l : lines) {
            g.blit(ArtScenesMod.id("textures/gui/wound_" + l[0] + ".png"), x, y, 0, 0, 7, 7, 7, 7);
            g.drawString(font, l[1], x + 10, y, colour(c, l[0], 0xA0A0A0));
            y += 10;
        }
        g.drawString(font, "喘不过气", x + 10, y, 0xFFD0D0D0);
        // Getting someone up: label and bar under the crosshair.
        int cx = g.guiWidth() / 2, by = g.guiHeight() / 2 + 16;
        g.drawCenteredString(font, "正在扶起", cx, by, 0xFFE0E0E0);
        g.blit(BAR, cx - 41, by + 10, 0, 0, 82, 5, 82, 5);
        RenderSystem.disableBlend();
    }
}
