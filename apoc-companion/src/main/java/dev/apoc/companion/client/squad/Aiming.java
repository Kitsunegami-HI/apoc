package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Seen;
import dev.apoc.companion.squad.Sightings;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the crosshair is on, as far as a ping reaches: from the eyes the way the player looks, the first entity (never
 * himself, nor what he rides) or block. Blocks are hit by their collision shape, so grass and flowers let the aim through
 * to the ground; but a door, trapdoor or fence gate is hit by its outline, so an open one is still hit. An item on the
 * ground is hit a little wider than it is, and anything farther off a little wider still.
 */
final class Aiming {
    /** How much wider than its box an item is hit, and how much wider per block away anything is (blocks). */
    private static final double ITEM_GRACE = 0.25, GRACE_PER_BLOCK = 0.004;

    /**
     * What was aimed at: what to send, what this client makes of it (the server reads it again for itself), and where.
     */
    record Aimed(Aim aim, PingKind kind, @Nullable Entity entity, Vec3 pos) {}

    private Aiming() {}

    static @Nullable Aimed aim(Minecraft mc, double range, float partialTick) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        Entity viewer = mc.getCameraEntity();
        if (player == null || level == null || viewer == null) return null;
        Vec3 eye = viewer.getEyePosition(partialTick);
        Vec3 look = viewer.getViewVector(partialTick);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
        BlockHitResult outline = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer));
        if (outline.getType() == HitResult.Type.BLOCK && Sightings.door(level.getBlockState(outline.getBlockPos()))
                && (block.getType() == HitResult.Type.MISS || outline.getLocation().distanceToSqr(eye) <= block.getLocation().distanceToSqr(eye))) {
            block = outline;
        }
        double reach = block.getType() == HitResult.Type.MISS ? range : block.getLocation().distanceTo(eye);
        Entity hit = null;
        Vec3 hitAt = null;
        double nearest = reach * reach;
        Entity ridden = player.getRootVehicle();
        AABB sweep = new AABB(eye, eye.add(look.scale(reach))).inflate(1.5);
        for (Entity e : level.getEntities(viewer, sweep, e -> e != player && !e.isSpectator() && (e.isPickable() || e instanceof ItemEntity))) {
            if (e == ridden || e.getRootVehicle() == ridden) continue;
            double grace = (e instanceof ItemEntity ? ITEM_GRACE : e.getPickRadius()) + GRACE_PER_BLOCK * Math.sqrt(e.distanceToSqr(eye));
            AABB box = e.getBoundingBox().inflate(grace);
            if (box.contains(eye)) continue;
            Vec3 at = box.clip(eye, end).orElse(null);
            if (at == null) continue;
            double d = at.distanceToSqr(eye);
            if (d < nearest) {
                nearest = d;
                hit = e;
                hitAt = at;
            }
        }
        if (hit != null) {
            PingKind kind = PingKind.of(Sightings.of(player, hit));
            return new Aimed(Aim.entity(hit.getId(), hitAt, look), kind, hit, hit.position());
        }
        if (block.getType() == HitResult.Type.BLOCK) {
            boolean door = Sightings.door(level.getBlockState(block.getBlockPos()));
            boolean bed = !door && Sightings.bed(level, block.getBlockPos());
            return new Aimed(Aim.block(block.getLocation(), block.getBlockPos(), block.getDirection(), look), PingKind.of(Seen.block(door, bed)), null,
                    block.getLocation());
        }
        return new Aimed(Aim.nothing(look), PingKind.NOTHING, null, end);
    }
}
