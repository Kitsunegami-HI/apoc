package dev.apoc.medical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.net.BodyState;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * A player from the front in their own skin, as a mirror shows them (their left arm on the left, as the HUD's figure), a
 * block to each part: coloured as the HUD colours it, with the marks of its wounds. A click picks the part. A non-player
 * with a body (a companion) has no player skin to show: it is drawn in a default player skin (one of vanilla's, picked
 * by its UUID as vanilla picks one for a player without a skin), all of it shown.
 */
public final class BodyFigure extends AbstractWidget {
    /** The figure's size, in pixels of the skin. */
    static final int WIDTH = 16, HEIGHT = 32;
    /** What pales the skin first, how strongly a hurt or whole part's colour then covers it, and the line around a part. */
    private static final int WASH = 0x70FFFFFF, HURT = 0xA0000000, WHOLE = 0x70000000, EDGE = 0xA022303C;
    /** A mark's size, and how far apart they are. */
    private static final int MARK = 7, MARK_STEP = 8;
    /** How much of a limb that is off is left, in pixels of the skin. */
    private static final int STUMP = 4;

    private final int scale;
    private final LivingEntity player;
    private final Supplier<BodyState> state;
    private final Supplier<Part> picked;
    private final Consumer<Part> pick;

    /** @param picked the part shown picked; it may give null, for none picked */
    BodyFigure(int x, int y, int scale, LivingEntity player, Supplier<BodyState> state, Supplier<Part> picked, Consumer<Part> pick) {
        super(x, y, WIDTH * scale, HEIGHT * scale, Component.empty());
        this.scale = scale;
        this.player = player;
        this.state = state;
        this.picked = picked;
        this.pick = pick;
    }

    /** Where a part is on the figure, in pixels of the skin. */
    static Rect pixels(Part part) {
        return switch (part) {
            case HEAD -> new Rect(4, 0, 8, 8);
            case CHEST -> new Rect(4, 8, 8, 6);
            case ABDOMEN -> new Rect(4, 14, 8, 6);
            case LEFT_ARM -> new Rect(0, 8, 4, 12);
            case RIGHT_ARM -> new Rect(12, 8, 4, 12);
            case LEFT_LEG -> new Rect(4, 20, 4, 12);
            case RIGHT_LEG -> new Rect(8, 20, 4, 12);
        };
    }

    /** Where a part is on the screen. */
    public Rect rectOf(Part part) {
        Rect r = pixels(part);
        return new Rect(getX() + r.x() * scale, getY() + r.y() * scale, r.width() * scale, r.height() * scale);
    }

    private @Nullable Part partAt(double x, double y) {
        for (Part p : Part.ALL) if (rectOf(p).contains(x, y)) return p;
        return null;
    }

    static Component name(Part part) {
        return Component.translatable("apoc_medical.part." + part.id());
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        BodyState body = state.get();
        skin(g, body);
        for (Part p : Part.ALL) {
            Rect r = rectOf(p);
            if (body != null) {
                BodyState.PartState part = body.parts().get(p.ordinal());
                int colour = HudMath.partColor(part, p == Part.CHEST && body.down().lethal(),
                        MedicalClientConfig.bodyHudColorBlind());
                Rect there = part.severed() ? r.top(STUMP * scale) : r;
                UiDraw.fill(g, there, WASH);
                UiDraw.fill(g, there, colour & 0xFFFFFF | (part.hp() < part.max() ? HURT : WHOLE));
            }
            UiDraw.outline(g, r, EDGE);
        }
        if (body != null) for (Part p : Part.ALL) marks(g, rectOf(p), p, body.parts().get(p.ordinal()));
        // A white line inside the red one: the part may be red itself. None picked (the status panel's figure), none.
        Part pick = picked.get();
        if (pick != null) {
            UiDraw.outline(g, rectOf(pick), 0xFFFFFFFF);
            UiDraw.outline(g, rectOf(pick).grow(1), UiSkin.get().colour(UiSkin.FOCUS));
        }
        Part hovered = isHovered() ? partAt(mouseX, mouseY) : null;
        if (hovered != null) {
            UiDraw.outline(g, rectOf(hovered), 0xFFFFFFFF);
            UiLayer ui = UiLayer.current();
            if (ui != null) ui.tooltip(name(hovered));
        }
    }

    /** The front of the player's skin, then its second layer where they wear it; of a limb that is off, what is left. */
    private void skin(GuiGraphics g, @Nullable BodyState body) {
        PlayerSkin skin = player instanceof AbstractClientPlayer p ? p.getSkin() : DefaultPlayerSkin.get(player.getUUID());
        ResourceLocation t = skin.texture();
        // A slim arm is a pixel narrower, at its outer side.
        int arm = skin.model() == PlayerSkin.Model.SLIM ? 3 : 4;
        face(g, t, 4, 0, 8, 8, 8, 8);
        face(g, t, 4, 8, 8, 12, 20, 20);
        face(g, t, 4 - arm, 8, arm, left(body, Part.LEFT_ARM), 36, 52);
        face(g, t, 12, 8, arm, left(body, Part.RIGHT_ARM), 44, 20);
        face(g, t, 4, 20, 4, left(body, Part.LEFT_LEG), 20, 52);
        face(g, t, 8, 20, 4, left(body, Part.RIGHT_LEG), 4, 20);
        if (shown(PlayerModelPart.HAT)) face(g, t, 4, 0, 8, 8, 40, 8);
        for (Part p : Part.ALL) if (prosthetic(body, p)) metal(g, rectOf(p));
        if (shown(PlayerModelPart.JACKET)) face(g, t, 4, 8, 8, 12, 20, 36);
        if (shown(PlayerModelPart.LEFT_SLEEVE) && !prosthetic(body, Part.LEFT_ARM)) face(g, t, 4 - arm, 8, arm, left(body, Part.LEFT_ARM), 52, 52);
        if (shown(PlayerModelPart.RIGHT_SLEEVE) && !prosthetic(body, Part.RIGHT_ARM)) face(g, t, 12, 8, arm, left(body, Part.RIGHT_ARM), 44, 36);
        if (shown(PlayerModelPart.LEFT_PANTS_LEG) && !prosthetic(body, Part.LEFT_LEG)) face(g, t, 4, 20, 4, left(body, Part.LEFT_LEG), 4, 52);
        if (shown(PlayerModelPart.RIGHT_PANTS_LEG) && !prosthetic(body, Part.RIGHT_LEG)) face(g, t, 8, 20, 4, left(body, Part.RIGHT_LEG), 4, 36);
    }

    private static boolean prosthetic(@Nullable BodyState body, Part limb) {
        return body != null && body.parts().get(limb.ordinal()).prosthetic();
    }

    /** A mechanical limb: a plate at either end, and rods and a joint between. */
    private void metal(GuiGraphics g, Rect r) {
        UiDraw.fill(g, r, 0xFF17181B);
        UiDraw.fill(g, r.top(3 * scale), 0xFF646A50);
        UiDraw.fill(g, r.top(3 * scale).top(1), 0xFF989E80);
        UiDraw.fill(g, r.inset(scale, 3 * scale, scale, 4 * scale), 0xFF7E848A);
        UiDraw.fill(g, new Rect(r.x(), r.y() + 5 * scale, r.width(), 2 * scale), 0xFF4B5056);
        UiDraw.fill(g, r.bottom(4 * scale), 0xFF4E533E);
        UiDraw.fill(g, r.bottom(4 * scale).top(scale), 0xFFBD9A52);
    }

    /** How long a limb is, in pixels of the skin: all of it, or its stump. */
    private static int left(@Nullable BodyState body, Part limb) {
        return body != null && body.parts().get(limb.ordinal()).severed() ? STUMP : 12;
    }

    /** Whether the skin's second layer is worn there: as the player has it; all of it on a default skin. */
    private boolean shown(PlayerModelPart part) {
        return !(player instanceof Player p) || p.isModelPartShown(part);
    }

    /** {@code w × h} of the skin from u,v, at x,y on the figure: turned about, as a mirror does. */
    private void face(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int u, int v) {
        RenderSystem.enableBlend();
        g.blit(texture, getX() + x * scale, getY() + y * scale, w * scale, h * scale, u + w, v, -w, h, 64, 64);
        RenderSystem.disableBlend();
    }

    /** The part's marks in its middle: down a limb, across the rest. */
    private static void marks(GuiGraphics g, Rect r, Part part, BodyState.PartState state) {
        boolean down = part.limb();
        List<HudMath.Mark> marks = HudMath.marks(state, ((down ? r.height() : r.width()) - MARK) / MARK_STEP + 1);
        int length = marks.size() * MARK_STEP - 1;
        for (int i = 0; i < marks.size(); i++) {
            int along = i * MARK_STEP - length / 2, across = -MARK / 2;
            HudMath.Mark m = marks.get(i);
            BodyHud.mark(g, Minecraft.getInstance().getGuiSprites(), m.injury(), m.treated(),
                    r.centreX() + (down ? across : along), r.centreY() + (down ? along : across));
        }
    }

    @Override
    public void onClick(double x, double y) {
        Part part = partAt(x, y);
        if (part != null) pick.accept(part);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
