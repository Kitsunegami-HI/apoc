package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Wheel;
import dev.apoc.companion.squad.WheelEntry;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The order wheel, drawn by code: a ring of {@link Wheel#SLOTS} sectors round the crosshair, each named outside the ring;
 * the five at the top about what the crosshair was on, tinted its colour; the rule of engagement in force marked; what
 * is not given dimmed. In the middle, whom the order is for (the mouse wheel changes it), and "cancel" with the pointer
 * there; under the wheel, what it was opened on, what the sector under the pointer does, and that the mouse wheel picks
 * whom. While the key is held and the wheel not yet open, a line under the crosshair says whom.
 */
final class WheelLayer {
    private static final int BASE = 0xB0181C22, EMPTY = 0x40181C22, DISABLED = 0x80101214, HOVER = 0xE0F2F2F2, HOVER_DISABLED = 0xB0707070;
    /** The gap between sectors, in radians. */
    private static final float GAP = 0.035f;

    private WheelLayer() {}

    /** The ring's outer radius on a screen {@code height} GUI pixels high. */
    static float outer(int height) {
        return Mth.clamp(height * 0.22f, 40, 80);
    }

    /** The ring's inner radius: inside it, letting go gives nothing. */
    static float inner(int height) {
        return outer(height) * 0.4f;
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        Aiming.Aimed on = CommandKey.wheelOn();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (on == null) {
            // The key held, the wheel not open yet: whom the orders are for, under the crosshair.
            if (CommandKey.held() && !mc.options.hideGui) {
                boxed(g, mc.font, Component.translatable("apoc_companion.wheel.recipient", Labels.recipient(SquadClient.selected() >= 0 ? SquadClient.selectedName() : null)),
                        g.guiWidth() / 2f, g.guiHeight() / 2f + 12, SquadClient.selected() >= 0 ? Palette.SELECTED : Palette.TEXT);
            }
            return;
        }
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f, cy = h / 2f, outer = outer(h), inner = inner(h);
        WheelEntry[] slots = CommandKey.slots(on);
        int hovered = CommandKey.hoveredSlot();
        boolean selectedAlready = on.entity() != null && on.entity().getId() == SquadClient.selected();
        int kindColour = Palette.of(on.kind());
        Engagement engagement = SquadClient.engagement();
        float half = (float) (Math.PI / Wheel.SLOTS);

        Draw.disc(g, cx, cy, outer + 3, 0x50000000);
        for (int slot = 0; slot < Wheel.SLOTS; slot++) {
            WheelEntry entry = slots[slot];
            float a = (float) Wheel.angleOf(slot), from = a - half + GAP, to = a + half - GAP;
            int fill = entry == null ? EMPTY : slot == hovered ? (entry.enabled() ? HOVER : HOVER_DISABLED) : entry.enabled() ? BASE : DISABLED;
            Draw.ring(g, cx, cy, inner, outer, from, to, fill);
            if (entry == null) continue;
            // A band along the rim: the target's colour for what is about it, the rule's for the rule in force.
            boolean context = Wheel.context(slot);
            if (context) Draw.ring(g, cx, cy, outer - 3, outer, from, to, Draw.fade(kindColour, entry.enabled() ? 1 : 0.35f));
            if (entry.engagement() != null) {
                int band = Palette.of(entry.engagement());
                Draw.ring(g, cx, cy, outer - 3, outer, from, to, Draw.fade(band, entry.engagement() == engagement ? 1 : 0.35f));
                if (entry.engagement() == engagement) Draw.ring(g, cx, cy, inner, inner + 2, from, to, band);
            }
        }
        // The pointer.
        float px = CommandKey.pointerX(), py = CommandKey.pointerY();
        Draw.disc(g, cx + px, cy + py, 2.6f, 0xC0000000);
        Draw.disc(g, cx + px, cy + py, 1.8f, hovered < 0 ? 0xFFB0B0B0 : 0xFFFFFFFF);
        g.flush();

        Font font = mc.font;
        for (int slot = 0; slot < Wheel.SLOTS; slot++) {
            WheelEntry entry = slots[slot];
            if (entry == null) continue;
            label(g, font, Labels.entry(entry, selectedAlready), cx, cy, outer + 5, (float) Wheel.angleOf(slot),
                    !entry.enabled() ? Palette.DIM : slot == hovered ? 0xFFFFFFFF : 0xFFDADADA);
        }
        WheelEntry hover = hovered < 0 ? null : slots[hovered];
        // In the middle: whom it goes to (with the pointer there, letting go gives nothing); a rule is the player's own,
        // a mark is for no one.
        boolean one = hover == null ? SquadClient.selected() >= 0 : recipient(hover, on.entity()) != null;
        Component middle = hover != null && hover.engagement() != null ? Component.translatable("apoc_companion.wheel.rule")
                : hover == WheelEntry.MARK ? Component.translatable("apoc_companion.wheel.mark.to")
                : Component.translatable("apoc_companion.wheel.to", Labels.recipient(recipient(hover, on.entity())));
        if (hover == null) {
            boxed(g, font, middle, cx, cy - 10, one ? Palette.SELECTED : Palette.TEXT);
            boxed(g, font, Component.translatable(slots[0] == WheelEntry.HUG ? "apoc_companion.wheel.more"
                    : slots[0] == WheelEntry.LINGER ? "apoc_companion.wheel.less" : "apoc_companion.wheel.cancel"),
                    cx, cy + 3, Palette.DIM);
        } else {
            boxed(g, font, middle, cx, cy - 4, one && hover.engagement() == null && hover != WheelEntry.MARK ? Palette.SELECTED : Palette.TEXT);
        }
        // Under the wheel: what it opened on, and what the sector does.
        int distance = (int) Math.round(mc.player.getEyePosition().distanceTo(on.pos()));
        Component target = on.kind() == PingKind.NOTHING ? Labels.kind(on.kind())
                : Component.translatable("apoc_companion.wheel.target", on.entity() != null && on.kind() != PingKind.GROUND ? on.entity().getDisplayName() : Labels.kind(on.kind()),
                Component.translatable("apoc_companion.squad.distance", distance));
        float below = cy + outer + 22;
        if (slots[Wheel.SECOND] == WheelEntry.SEARCH_FOLLOW) {
            int m = SquadClient.valueMode;
            target = Component.translatable("apoc_companion.field.status", SquadClient.searching,
                    dev.apoc.companion.squad.FieldTrips.threshold(m, 3), dev.apoc.companion.squad.FieldTrips.threshold(m, 2),
                    dev.apoc.companion.squad.FieldTrips.threshold(m, 1));
        } else if (hover == null && SquadClient.downtime() && on.kind() == PingKind.MINE
                && !(on.entity() instanceof dev.apoc.companion.CompanionEntity c && c.reserve())) {
            target = Component.translatable("apoc_companion.together.hint", mc.options.keySprint.getTranslatedKeyMessage());
        } else if (hover == null) target = Component.translatable("apoc_companion.field.hint", mc.options.keyShift.getTranslatedKeyMessage());
        boxed(g, font, target, cx, below, kindColour);
        if (hover != null) boxed(g, font, Labels.description(hover, selectedAlready), cx, below + 12, hover.enabled() ? Palette.TEXT : Palette.DIM);
        boxed(g, font, Component.translatable("apoc_companion.wheel.scroll"), cx, below + 24, Palette.DIM);
    }

    /** Whom an entry's order goes to: her, for the ones about one's own companion; the selected one; or all (null). */
    private static @Nullable Component recipient(@Nullable WheelEntry entry, @Nullable Entity on) {
        if (entry == WheelEntry.DOWNTIME) return null;
        if ((entry != null && entry.social() || entry == WheelEntry.OFFER_FOOD || entry == WheelEntry.HER_FOLLOW || entry == WheelEntry.HER_HOLD || entry == WheelEntry.SELECT) && on != null) return on.getDisplayName();
        return SquadClient.selected() >= 0 ? SquadClient.selectedName() : null;
    }

    /** Text centred on {@code x}, on a dark box. */
    private static void boxed(GuiGraphics g, Font font, Component text, float x, float y, int argb) {
        int width = font.width(text);
        float left = x - width / 2f;
        g.fill((int) left - 3, (int) y - 2, (int) (left + width) + 3, (int) y + 10, 0xA0000000);
        Draw.text(g, font, text, left, y, argb);
    }

    /** A sector's name just outside the ring, set off to the side it is on. */
    private static void label(GuiGraphics g, Font font, Component text, float cx, float cy, float r, float angle, int argb) {
        float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle);
        float x = cx + sin * r, y = cy - cos * r;
        int width = font.width(text);
        float left = sin > 0.25f ? x : sin < -0.25f ? x - width : x - width / 2f;
        float top = cos > 0.3f ? y - 9 : cos < -0.3f ? y + 1 : y - 4;
        g.fill((int) left - 2, (int) top - 1, (int) left + width + 2, (int) top + 9, 0x90000000);
        Draw.text(g, font, text, left, top, argb);
    }
}
