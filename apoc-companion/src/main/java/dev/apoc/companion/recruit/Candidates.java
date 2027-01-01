package dev.apoc.companion.recruit;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Personas;
import dev.apoc.companion.character.Recruitment;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.mobs.bandit.gun.Firearm;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Shared public posts at the ark. Each character has one unowned representative here,
 * regardless of how many players have already recruited their own companion.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Candidates {
    /** How often the arrivals point is looked over (ticks). */
    static final int EVERY = 100;
    /** Where they stand: not on the point (the way in), between these many blocks from it, at most this far up or down. */
    static final int NEAR = 3, FAR = 8, RISE = 2;
    /** How far apart they stand, and how far about the point one already standing is looked for (blocks). */
    static final double APART = 2.0, LOOK = 24;
    /** How far from a door or a gate they keep, so as not to stand in the way through it (blocks, every way). */
    static final int DOORWAY = 2;
    /** How far from where she stands she keeps (blocks). */
    public static final int REACH = 2;

    private Candidates() {}

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        Optional<GlobalPos> at = ArkQuery.get().returnPoint(server, ArkQuery.Return.EXTRACTED);
        if (at.isEmpty()) return;
        ServerLevel level = server.getLevel(at.get().dimension());
        if (level != null) stand(level, at.get().pos());
    }

    /** Volunteers by id, followed by the reserve desk so it never takes a volunteer spot. */
    public static List<ResourceLocation> characters() {
        List<ResourceLocation> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Persona> e : Personas.LOADER.entries().entrySet()) {
            if (e.getValue().recruit() == Recruitment.ASK) out.add(e.getKey());
        }
        out.sort(Comparator.comparing(ResourceLocation::toString));
        if (Reserves.available(Specialty.ASSAULT) && !out.contains(Reserves.DESK)) out.add(Reserves.DESK);
        return out;
    }

    static boolean atDesk(CompanionEntity post) {
        if (!post.candidate() || post.keepsShop() || !post.character().equals(Reserves.DESK)
                || !(post.level() instanceof ServerLevel level)) return false;
        return ArkQuery.get().returnPoint(level.getServer(), ArkQuery.Return.EXTRACTED)
                .filter(at -> at.dimension().equals(level.dimension()) && post.blockPosition().closerThan(at.pos(), LOOK)).isPresent();
    }

    /**
     * Stands each character who joins when asked, nobody's and not standing near {@code at} yet, a few blocks from it; the
     * ones it stood. Nothing while the place, or what stands there, is not loaded (so none stands twice).
     */
    public static List<CompanionEntity> stand(ServerLevel level, BlockPos at) {
        if (!loaded(level, at)) return List.of();
        Set<ResourceLocation> present = new HashSet<>();
        List<CompanionEntity> standing = level.getEntitiesOfClass(CompanionEntity.class, new AABB(at).inflate(LOOK),
                c -> c.candidate() && c.getOwnerUUID() == null);
        List<Vec3> used = new ArrayList<>();
        for (CompanionEntity c : standing) {
            if (!c.isAlive()) continue;
            if (present.add(c.character())) used.add(c.position());
            else c.discard();
        }
        List<CompanionEntity> stood = new ArrayList<>();
        for (ResourceLocation who : characters()) {
            if (present.contains(who)) continue;
            BlockPos spot = spot(level, at, used);
            if (spot == null) return stood;
            CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
            if (her == null) return stood;
            Vec3 feet = spot.getBottomCenter();
            float yaw = (float) (Mth.atan2(at.getZ() + 0.5 - feet.z, at.getX() + 0.5 - feet.x) * Mth.RAD_TO_DEG) - 90;
            her.moveTo(feet.x, feet.y, feet.z, yaw, 0);
            her.setYHeadRot(yaw);
            her.setYBodyRot(yaw);
            dress(her, who);
            if (!level.addFreshEntity(her)) continue;
            used.add(feet);
            stood.add(her);
        }
        return stood;
    }

    /**
     * Whether every chunk she may stand or keep in about {@code at} is read in, with what stands there: one standing in the
     * next chunk over, not read in yet, would be missed and another of her stood (and two of her taken on).
     */
    static boolean loaded(ServerLevel level, BlockPos at) {
        int reach = FAR + REACH + 1;
        ChunkPos from = new ChunkPos(at.offset(-reach, 0, -reach)), to = new ChunkPos(at.offset(reach, 0, reach));
        for (int x = from.x; x <= to.x; x++) {
            for (int z = from.z; z <= to.z; z++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return level.isLoaded(at);
    }

    /** {@code her} as {@code who}, waiting to be asked: her name, her everyday clothes, her gun loaded, keeping to her place. */
    public static void dress(CompanionEntity her, ResourceLocation who) {
        her.setCharacter(who);
        her.setCandidate(true);
        her.setOutfit(Outfit.SHOP);
        her.setCustomName(Component.translatable(Reserves.DESK.equals(who) ? "apoc_companion.reserve.desk" : Personas.of(who).name()));
        her.restrictTo(her.blockPosition(), REACH);
        if (her.getMainHandItem().isEmpty()) {
            her.setItemSlot(EquipmentSlot.MAINHAND, ShopGear.gun());
            Firearm gun = her.firearm();
            if (gun != null) gun.load(her);
        }
    }

    /** The nearest place a few blocks from {@code at} where she can stand, not too near any of {@code used}; null if none. */
    static BlockPos spot(ServerLevel level, BlockPos at, List<Vec3> used) {
        List<BlockPos> ring = new ArrayList<>();
        for (int dx = -FAR; dx <= FAR; dx++) {
            for (int dz = -FAR; dz <= FAR; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 < NEAR * NEAR || d2 > FAR * FAR) continue;
                for (int dy = -RISE; dy <= RISE; dy++) ring.add(at.offset(dx, dy, dz));
            }
        }
        ring.sort(Comparator.<BlockPos>comparingDouble(p -> p.distSqr(at)).thenComparingInt(p -> Math.abs(p.getY() - at.getY()))
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        for (BlockPos p : ring) {
            Vec3 feet = p.getBottomCenter();
            if (used.stream().anyMatch(u -> u.distanceToSqr(feet) < APART * APART)) continue;
            if (standable(level, p)) return p;
        }
        return null;
    }

    /** A push or a ride must not turn a public post into a wandering copy. */
    public static void returnToPost(CompanionEntity her) {
        if (!(her.level() instanceof ServerLevel level) || !her.candidate() || her.getOwnerUUID() != null) return;
        BlockPos home = her.getRestrictCenter();
        if (her.isPassenger()) her.stopRiding();
        her.getNavigation().stop();
        if (!level.isLoaded(home) || !level.noCollision(her.getType().getDimensions().makeBoundingBox(home.getBottomCenter()))) {
            // The normal arrivals pass can replace an obstructed post on safe ground.
            her.discard();
            return;
        }
        her.setDeltaMovement(Vec3.ZERO);
        her.moveTo(home.getBottomCenter());
        her.fallDistance = 0;
    }

    private static boolean standable(ServerLevel level, BlockPos p) {
        BlockPos below = p.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return false;
        if (!level.getFluidState(p).isEmpty() || !level.getFluidState(p.above()).isEmpty()) return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-DOORWAY, -1, -DOORWAY), p.offset(DOORWAY, 2, DOORWAY))) {
            net.minecraft.world.level.block.state.BlockState s = level.getBlockState(q);
            if (s.is(net.minecraft.tags.BlockTags.DOORS) || s.is(net.minecraft.tags.BlockTags.FENCE_GATES)) return false;
        }
        AABB box = ApocCompanion.COMPANION.get().getDimensions().makeBoundingBox(p.getBottomCenter());
        return level.noCollision(box);
    }
}
