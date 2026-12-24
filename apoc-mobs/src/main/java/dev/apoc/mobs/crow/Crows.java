package dev.apoc.mobs.crow;

import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the crows and their flocks, and knows what is so for all of them: what frightens them, where they live. */
public final class Crows {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMobs.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMobs.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<Crow>> CROW = TYPES.register("crow", () ->
            EntityType.Builder.of(Crow::new, MobCategory.CREATURE)
                    .sized(0.4F, 0.45F)
                    .eyeHeight(0.38F)
                    .clientTrackingRange(7)
                    .updateInterval(2)
                    .build(ApocMobs.MODID + ":crow"));
    public static final DeferredHolder<EntityType<?>, EntityType<CrowFlock>> FLOCK = TYPES.register("crow_flock", () ->
            EntityType.Builder.<CrowFlock>of(CrowFlock::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F)
                    .fireImmune()
                    // As far as the world is seen: vanilla cuts it to the view distance.
                    .clientTrackingRange(32)
                    .updateInterval(40)
                    .build(ApocMobs.MODID + ":crow_flock"));
    private static final DeferredItem<Item> EGG = ITEMS.register("crow_spawn_egg", () -> new DeferredSpawnEggItem(CROW, 0x17181C, 0x4A4E5C, new Item.Properties()));

    /** Structures crows live about, besides the towns. */
    public static final TagKey<Structure> HAUNTS = TagKey.create(Registries.STRUCTURE, ApocMobs.id("crows"));

    /** Further than this from everybody one is taken away. */
    public static final double GONE = 96;
    /** A noise is heard by them so much less far than it carries: a shot (64) forty-eight blocks off. No further than {@link #FURTHEST}. */
    private static final double HEARD = 0.75, FURTHEST = 96;
    /** As loud as this, a noise has them all up in the air; one less loud only from where it is made. */
    private static final double LOUD = 24;
    /** A flock over it starts at a noise this loud: a shot. */
    private static final double SHOT = 40;
    /** So many of the perches found are looked at more closely. */
    private static final int FEW = 6;
    /** What is posted as a noise and is smelt: blood. */
    private static final ResourceLocation SMELL = ResourceLocation.fromNamespaceAndPath("apoc_medical", "blood");
    /** A bandit's gun, as a player's is posted. */
    private static final float GUN = 64;

    private Crows() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(CROW.get(), Crow.createAttributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(EGG);
        });
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> {
            event.addListener(Footholds.LOADER);
            event.addListener(FlockPlaces.LOADER);
        });
        NeoForge.EVENT_BUS.addListener((NoiseEvent event) -> {
            if (!event.kind().equals(SMELL)) startle(event.level(), event.pos(), event.loudness());
        });
        // Not only the players' side makes noise, and lib's event is for theirs alone.
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate event) -> {
            if (event.getLevel() instanceof ServerLevel level) startle(level, event.getExplosion().center(), GUN);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof Projectile shot && !(shot instanceof AbstractArrow) && !event.loadedFromDisk()
                    && event.getLevel() instanceof ServerLevel level && shot.getOwner() instanceof Bandit) startle(level, shot.position(), GUN);
        });
        CrowSpawner.register();
        FlockPlaces.register();
    }

    /** What crows do at a noise that carries {@code loudness} blocks. */
    public static void startle(ServerLevel level, Vec3 at, double loudness) {
        double reach = Math.min(loudness * HEARD, FURTHEST);
        if (reach < 1) return;
        boolean loud = loudness >= LOUD;
        for (Crow crow : level.getEntitiesOfClass(Crow.class, new AABB(at, at).inflate(reach), c -> c.isAlive() && c.position().distanceToSqr(at) <= reach * reach)) {
            // All at once, but not on the same tick; the far ones a moment later.
            crow.frighten(at, loud, crow.getRandom().nextInt(5) + (int) (Math.sqrt(crow.position().distanceToSqr(at)) / 8));
        }
        if (loudness >= SHOT) CrowFlock.startle(level, at, reach);
    }

    /** From dusk to dawn, when they sleep. */
    public static boolean night(ServerLevel level) {
        long hour = Math.floorMod(level.getDayTime(), 24000L);
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasFixedTime() && hour >= 12800 && hour < 23200;
    }

    /** Whether weather is on in which none stays out: thunder, or one of apoc-raid's disasters. */
    public static boolean storm(ServerLevel level, BlockPos at) {
        return level.isThundering() || RegionQuery.get().disasters(level, at).stream()
                .anyMatch(d -> d.intensity() > 0.05F && d.phase() != DisasterEvent.Phase.CALM && d.phase() != DisasterEvent.Phase.EASING);
    }

    /** Whether they live there: on town land, or at one of the structures {@link #HAUNTS}. */
    public static boolean home(ServerLevel level, BlockPos at) {
        return TownQuery.get().isTown(level, at) || haunt(level, at);
    }

    /** Whether one of {@link #HAUNTS} is in that chunk or one beside it. Of loaded chunks alone. */
    static boolean haunt(ServerLevel level, BlockPos at) {
        Optional<HolderSet.Named<Structure>> haunts = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getTag(HAUNTS);
        if (haunts.isEmpty()) return false;
        int x = SectionPos.blockToSectionCoord(at.getX()), z = SectionPos.blockToSectionCoord(at.getZ());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(x + dx, z + dz);
            if (chunk == null) continue;
            for (Holder<Structure> structure : haunts.get()) if (!chunk.getReferencesForStructure(structure.value()).isEmpty()) return true;
        }
        return false;
    }

    /**
     * How good a perch is with these people about and others sitting there: over their heads, near them, a sign or a wire rather
     * than a roof, beside others but not on them. Minus infinity where none sits. Whether it sees them from there is asked of the
     * best alone ({@link #best}).
     */
    private static double score(Perch perch, List<? extends Player> people, List<Vec3> seats, RandomSource random) {
        Vec3 foot = perch.foot();
        double score = random.nextDouble() * 2.5 + (perch.liked() ? 3 : 0);
        Player nearest = null;
        double near = 40 * 40;
        for (Player p : people) {
            double d = p.position().distanceToSqr(foot);
            if (d < 7 * 7) return Double.NEGATIVE_INFINITY;
            if (d < near) {
                near = d;
                nearest = p;
            }
        }
        int beside = 0;
        for (Vec3 seat : seats) {
            double d = seat.distanceToSqr(foot);
            if (d < 0.55 * 0.55) return Double.NEGATIVE_INFINITY;
            if (d < 8 * 8) beside++;
        }
        score += Math.min(beside, 2) * 0.8;
        if (nearest == null) return score;
        double over = foot.y - nearest.getEyeY();
        if (over < 0.4) return Double.NEGATIVE_INFINITY;
        if (near < Crow.SEES * Crow.SEES) score += 2;
        return score + (over < 1.5 ? 0 : over < 10 ? 1.5 : over < 18 ? 0 : -2);
    }

    /** One perch and how good it is. */
    private record Scored(Perch perch, double score) {}

    /** The best few of {@code perches}, the best first: those from which it sees somebody before the others. {@code bonus} adds to the score. */
    static List<Perch> best(ServerLevel level, List<Perch> perches, List<? extends Player> people, List<Vec3> seats, RandomSource random, ToDoubleFunction<Perch> bonus) {
        List<Scored> found = new ArrayList<>();
        for (Perch p : perches) {
            double score = score(p, people, seats, random);
            if (score > Double.NEGATIVE_INFINITY) found.add(new Scored(p, score + bonus.applyAsDouble(p)));
        }
        found.sort(Comparator.comparingDouble(s -> -s.score));
        List<Scored> few = new ArrayList<>();
        for (Scored s : found.subList(0, Math.min(FEW, found.size()))) few.add(people.stream().anyMatch(p -> p.position().distanceToSqr(s.perch.foot()) < 40 * 40 && sees(level, s.perch.foot(), p)) ? new Scored(s.perch, s.score + 3) : s);
        few.sort(Comparator.comparingDouble(s -> -s.score));
        return few.stream().map(Scored::perch).toList();
    }

    /** Whether one with its feet at {@code foot} has {@code p}'s head in sight. */
    static boolean sees(Level level, Vec3 foot, Player p) {
        // From a little over its own eyes: a fence stops what comes half a block over its top, sight too.
        return level.clip(new ClipContext(foot.add(0, 0.55, 0), p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /** Whether the chunk runs, and those round it are there to fly through. */
    static boolean runs(ServerLevel level, BlockPos at) {
        return level.isPositionEntityTicking(at) && level.getChunkSource().getChunkNow(new ChunkPos(at).x, new ChunkPos(at).z) != null;
    }
}
