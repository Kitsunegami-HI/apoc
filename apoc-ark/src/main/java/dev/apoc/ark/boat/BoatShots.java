package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.compat.tacz.BoatBullets;
import dev.apoc.ark.mixin.boat.ArrowAccess;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Shots from a deck. The server has the shooter on its own boat, blocks ahead of where they saw themselves as they aimed and
 * turned further; whatever they shoot or throw, TaCZ's bullets among it, starts from where they saw themselves instead. Unless
 * somebody on the same boat is in its way: those the server has where the shooter does, on the boat, and it stays there.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class BoatShots {
    /** How far ahead somebody aboard is looked for, in blocks, and how near the shot has to pass them. */
    private static final double ABOARD = 16, NEAR = 0.4;
    /** A shot starts no further from its shooter than this. */
    private static final double HAND = 4;

    /** Kept only on the shot, without keeping the boat alive. */
    private record From(int boat, BoatPose pose) {}

    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocArk.MODID);
    private static final Supplier<AttachmentType<From>> FROM = ATTACHMENTS.register("shot_from_boat", () -> AttachmentType.builder(() -> new From(-1, null)).build());

    private BoatShots() {}

    /** After those who make it faster or throw it off its aim. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void shot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile shot) || !(shot.getOwner() instanceof ServerPlayer shooter)) return;
        CabinBoat boat = Aboard.boat(shooter);
        if (boat == null || shot.distanceToSqr(shooter.getEyePosition()) > HAND * HAND) return;
        BoatPose now = boat.now, seen = boat.at(boat.clock - Aboard.make(shooter).lag);
        // One who sits says which way they look in the world, as they saw it; one who stands says it on the boat.
        BoatPose aimed = shooter.isPassenger() ? seen : now;
        Vec3 from = now.in(shot.position()), way = aimed.turnIn(shot.getDeltaMovement());
        BoatPose starts = amongThemselves(shooter, boat, now.out(from), now.turnOut(way)) ? now : seen;
        shot.setData(FROM, new From(boat.getId(), starts));
        if (starts.equals(aimed) && starts == now) return;
        Vec3 at = starts.out(from), v = starts.turnOut(way);
        shot.setPos(at.x, at.y, at.z);
        shot.setDeltaMovement(v);
        if (v.lengthSqr() > 0) shot.setYRot((float) (Mth.atan2(v.x, v.z) * Mth.RAD_TO_DEG));
        shot.setOldPosAndRot();
    }

    /** A blast can reach her bow without ever finding her among the entities it strikes. */
    @SubscribeEvent
    static void blast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (CabinBoat boat : CabinBoat.in(level)) {
            Vec3 center = event.getExplosion().center();
            double distance = Math.sqrt(BoatShape.off(boat.now.in(center))), radius = event.getExplosion().radius();
            // What stands between shields her as it would anybody.
            if (distance <= 2 * radius) boat.damage(Hull.blast(distance, radius, Explosion.getSeenPercent(center, boat)), 1);
        }
    }

    /** Ticks in which a shot is off the boat it was fired from. */
    private static final int OUT = 5;

    /** Arrows in the air and bullets. A trident comes back to whoever threw it, through anything. */
    private static boolean stoppable(Projectile shot) {
        if (shot instanceof AbstractArrow arrow) return !(arrow instanceof ThrownTrident) && !arrow.isNoPhysics() && !((ArrowAccess) arrow).apoc_ark$inGround();
        return ModList.get().isLoaded("tacz") && BoatBullets.bullet(shot);
    }

    private static boolean before(ServerLevel level, Projectile shot, Vec3 start, Vec3 hit) {
        return level.clip(new ClipContext(start, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot)).getType() != HitResult.Type.MISS
                || ProjectileUtil.getEntityHitResult(level, shot, start, hit, new AABB(start, hit).inflate(1), e -> e instanceof LivingEntity && e.isPickable() && e != shot.getOwner(), 0.3f) != null;
    }

    /** The first solid thing in the next step, looking on through each window to whatever is behind it. */
    @SubscribeEvent
    static void flying(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile shot) || !(shot.level() instanceof ServerLevel level) || !stoppable(shot)) return;
        List<CabinBoat> boats = CabinBoat.in(level);
        if (boats.isEmpty()) return;
        Vec3 start = shot.position(), way = shot.getDeltaMovement(), end = start.add(way);
        if (way.lengthSqr() == 0) return;
        From own = shot.getExistingDataOrNull(FROM);
        CabinBoat struck = null;
        Vec3 hit = null;
        double reach = way.length(), least = Double.MAX_VALUE;
        for (CabinBoat boat : boats) {
            BoatPose pose = own != null && own.boat() == boat.getId() && shot.tickCount <= OUT ? own.pose() : boat.now;
            Vec3 from = pose.in(start);
            if (BoatShape.far(from, reach)) continue;
            Vec3 to = from.add(pose.turnIn(way).scale(1 + 1e-9));
            for (AABB box : boat.solid()) {
                if (box.contains(from)) continue;
                Vec3 at = box.clip(from, to).orElse(null);
                if (at == null || at.distanceToSqr(from) >= least || BoatShape.window(at)) continue;
                least = at.distanceToSqr(from);
                struck = boat;
                hit = pose.out(at);
            }
        }
        // Whoever, or whatever block, is before the wall has it first: then it flies as ever.
        if (struck == null || before(level, shot, start, hit)) return;
        event.setCanceled(true);
        if (shot instanceof AbstractArrow arrow) {
            level.playSound(null, hit.x, hit.y, hit.z, ((ArrowAccess) arrow).apoc_ark$hitSound(), arrow.getSoundSource(), 1, 1.2f);
            struck.damage(2, 0);
        } else struck.damage(BoatBullets.hit(shot, hit, start, end) / 4, 0);
        if (shot.isAlive()) shot.discard();
    }

    private static boolean amongThemselves(ServerPlayer shooter, CabinBoat boat, Vec3 from, Vec3 way) {
        Vec3 to = from.add(way.normalize().scale(ABOARD));
        return Stream.concat(boat.aboard.stream(), BoatSeat.sitting(boat).stream())
                .anyMatch(e -> e != shooter && e.isPickable() && (e.getBoundingBox().inflate(NEAR).contains(from) || e.getBoundingBox().inflate(NEAR).clip(from, to).isPresent()));
    }

    /** What a client says of its view as it uses something, in the world, as the server has it: that is turned further. */
    public static float view(Entity player, float yaw) {
        Aboard b = Aboard.of(player);
        if (b == null || b.boat == null || player.isPassenger()) return yaw;
        return Mth.wrapDegrees((float) (yaw - b.boat.at(b.boat.clock - b.lag).yaw() + b.boat.now.yaw()));
    }
}
