package dev.apoc.mobs.horde;

import dev.apoc.mobs.mixin.ArrowHits;
import dev.apoc.mobs.mixin.ProjectileHits;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One shot may cross several crowds. Spend its pierces in flight order, leaving damage to vanilla. */
final class HordeShots {
    // ProjectileUtil expands targets by this much when looking for an impact.
    private static final float MARGIN = 0.3F;

    private record Hit(double distance, @Nullable Horde horde, int index) {}

    private HordeShots() {}

    static void check(ServerLevel level, Collection<Horde> hordes) {
        Map<Projectile, List<Hit>> hits = new HashMap<>();
        Walkers.Walker one = new Walkers.Walker();
        for (Horde horde : hordes) {
            if (horde.level == level && horde.sea != null && horde.sea.ready()) SeaShots.check(level, horde);
            HordeCrowd crowd = horde.crowd;
            if (horde.level != level || crowd == null || crowd.isRemoved()) continue;
            for (Projectile shot : level.getEntitiesOfClass(Projectile.class, crowd.bounds().inflate(16))) {
                Vec3 from = shot.position(), velocity = shot.getDeltaMovement();
                if (velocity.lengthSqr() < 1.0e-6 || shot instanceof AbstractArrow arrow && arrow.isNoPhysics()) continue;
                Vec3 to = from.add(velocity.scale(2));
                if (!crowd.bounds().inflate(1).intersects(new AABB(from, to).inflate(0.01))) continue;
                for (int i = crowd.first(); i < crowd.count(); i++) {
                    if (!crowd.walker(i, 0, one)) continue;
                    AABB box = new AABB(one.x - 0.3, one.y, one.z - 0.3, one.x + 0.3, one.y + 1.95, one.z + 0.3);
                    Vec3 contact = box.inflate(MARGIN).clip(from, to).orElse(null);
                    if (contact != null) hits.computeIfAbsent(shot, s -> new ArrayList<>()).add(new Hit(from.distanceToSqr(contact), horde, i));
                }
            }
        }
        if (hits.isEmpty()) return;
        hits.forEach((shot, contacts) -> resolve(level, shot, contacts));
        // These changes precede the level tick. Send the whole volley together before vanilla polls the data.
        for (Horde horde : hordes) if (horde.level == level && horde.crowd != null) horde.crowd.sendChanges();
    }

    private static void resolve(ServerLevel level, Projectile shot, List<Hit> contacts) {
        int remaining = 1;
        if (shot instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0) {
            var pierced = ((ArrowHits) arrow).apoc_mobs$pierced();
            remaining += arrow.getPierceLevel() - (pierced == null ? 0 : pierced.size());
        }
        Vec3 from = shot.position(), to = from.add(shot.getDeltaMovement().scale(2));
        Vec3 end = new LoadedBlocks(level).clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot)).getLocation();
        double stop = from.distanceToSqr(end);
        // Include walkers made real on the previous tick.
        for (Entity entity : level.getEntities(shot, new AABB(from, end).inflate(1), ((ProjectileHits) shot)::apoc_mobs$canHit)) {
            Vec3 contact = entity.getBoundingBox().inflate(MARGIN).clip(from, end).orElse(null);
            if (contact != null) contacts.add(new Hit(from.distanceToSqr(contact), null, -1));
        }
        contacts.sort(Comparator.comparingDouble(Hit::distance));
        for (Hit contact : contacts) {
            if (contact.distance >= stop || remaining <= 0) break;
            if (contact.horde == null || contact.horde.hit(contact.index)) remaining--;
        }
    }
}
