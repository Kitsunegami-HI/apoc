package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.PingKind;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The squad's marks over the world, seen through walls: an icon by kind on the spot, and over it who made it, how far it
 * is and the order it carries, so the words do not cover what is marked. A mark on an entity follows it while this client
 * has it. Off the screen, a smaller icon on a ring inside the screen's edge points the way, kept clear of the squad's lines
 * at the left. While the wheel is open they are dimmed. And the companion the player has selected, in brackets.
 */
final class MarkLayer {
    /** Half an icon's size, on the screen and off it (GUI pixels). */
    private static final float SIZE = 5.5f, EDGE_SIZE = 4f;
    /** How long a mark takes to pop in, and to fade out (milliseconds). */
    private static final long POP_MS = 220, FADE_MS = 1200;

    private MarkLayer() {}

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null || mc.player == null) return;
        float partialTick = delta.getGameTimeDeltaPartialTick(true);
        int w = g.guiWidth(), h = g.guiHeight();
        float dim = CommandKey.wheelOn() != null ? 0.35f : 1;
        selection(g, mc, partialTick, w, h, dim);
        long now = Util.getMillis();
        for (SquadClient.Shown mark : SquadClient.marks(now)) mark(g, mc, mark, now, partialTick, w, h, dim);
    }

    private static void mark(GuiGraphics g, Minecraft mc, SquadClient.Shown mark, long now, float partialTick, int w, int h, float dim) {
        Vec3 at = anchor(mc, mark, partialTick);
        Projection.OnScreen p = Projection.project(at, w, h);
        if (p == null) return;
        float alpha = Math.min(1, (mark.until() - now) / (float) FADE_MS) * dim;
        float pop = 1 + 0.7f * Math.max(0, 1 - (now - mark.born()) / (float) POP_MS);
        Font font = mc.font;
        int distance = (int) Math.round(Projection.camera().distanceTo(at));
        Component far = Component.translatable("apoc_companion.squad.distance", distance);
        if (!p.visible()) {
            float x = p.x(), y = clearOfLines(x, p.y());
            Icons.draw(g, mark.kind(), x, y, EDGE_SIZE * pop, alpha * 0.9f);
            g.flush();
            Draw.centred(g, font, far, x, y + EDGE_SIZE + 3, Draw.fade(Palette.TEXT, alpha * 0.9f));
            return;
        }
        Icons.draw(g, mark.kind(), p.x(), p.y(), SIZE * pop, alpha);
        g.flush();
        float y = p.y() - SIZE * pop - 3;
        if (mark.order() != null) {
            y -= 10;
            Draw.centred(g, font, Component.translatable("apoc_companion.squad.mark.order", Labels.recipient(mark.to()), Labels.order(mark.order())),
                    p.x(), y, Draw.fade(Palette.of(mark.kind()), alpha));
        }
        Draw.centred(g, font, Component.translatable("apoc_companion.squad.mark", mark.name(), far), p.x(), y - 10, Draw.fade(Palette.TEXT, alpha));
    }

    /** An off-screen mark at {@code y} on the left moved above or below the squad's lines, if it would sit on them. */
    private static float clearOfLines(float x, float y) {
        int[] lines = SquadHud.area();
        if (lines == null || x - EDGE_SIZE - 12 > lines[2] || y + EDGE_SIZE + 12 < lines[1] || y - EDGE_SIZE - 2 > lines[3]) return y;
        return y < (lines[1] + lines[3]) / 2f ? lines[1] - EDGE_SIZE - 14 : lines[3] + EDGE_SIZE + 3;
    }

    /**
     * Where a mark's icon sits: over the head of the entity it is on (low over one lying down), on the spot it marks, in
     * the middle of a door.
     */
    private static Vec3 anchor(Minecraft mc, SquadClient.Shown mark, float partialTick) {
        if (mark.entity() >= 0) {
            Entity e = mc.level.getEntity(mark.entity());
            if (e != null && !e.isRemoved()) {
                float height = mark.kind() == PingKind.DOWNED ? Math.min(e.getBbHeight(), 0.6f) : e.getBbHeight();
                return e.getPosition(partialTick).add(0, height + 0.45, 0);
            }
            return mark.pos().add(0, mark.kind() == PingKind.ITEM || mark.kind() == PingKind.DOWNED ? 0.8 : 1.4, 0);
        }
        return mark.kind() == PingKind.DOOR ? mark.pos().add(0, 0.5, 0) : mark.kind() == PingKind.BED ? mark.pos().add(0, 0.8, 0) : mark.pos();
    }

    /** Brackets round the selected companion, if this client has her and she is on the screen. */
    private static void selection(GuiGraphics g, Minecraft mc, float partialTick, int w, int h, float dim) {
        int id = SquadClient.selected();
        if (id < 0) return;
        Entity her = mc.level.getEntity(id);
        if (her == null || her.isRemoved()) return;
        Vec3 offset = her.getPosition(partialTick).subtract(her.position());
        AABB box = her.getBoundingBox().move(offset).inflate(0.1);
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
            Projection.OnScreen p = Projection.project(corner, w, h);
            if (p == null || !p.visible()) return;
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            x1 = Math.max(x1, p.x());
            y1 = Math.max(y1, p.y());
        }
        Icons.brackets(g, x0, y0, x1, y1, Draw.fade(Palette.SELECTED, dim));
        g.flush();
        Draw.centred(g, mc.font, Component.translatable("apoc_companion.squad.selected.tag"), (x0 + x1) / 2, y0 - 11, Draw.fade(Palette.SELECTED, dim));
    }
}
