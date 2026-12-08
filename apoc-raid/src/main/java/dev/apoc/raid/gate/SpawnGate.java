package dev.apoc.raid.gate;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.lib.ApocConfig;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.SpawnOrigin.Kind;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * The spawn gate (design doc: apoc-raid, spawn director and gate; core guards). Every mob let into a level is marked
 * with where it came from ({@link SpawnOrigin}) and counted by origin and mod ({@link #admitted()}); with the lib's
 * {@code violationLog} on, each one is logged with the route it took, and the counts are summed up as the server stops.
 * For now the gate only marks and records: nothing is turned away, and the pack rule
 * ({@code spawnGate.exclusiveDimensions}) is not enforced. The lib's {@link ViolationLog} is for what is refused, so the
 * gate writes nothing there until it refuses something (under {@link #GUARD}).
 *
 * <p>Where the mark comes from, first to last:
 * <ol>
 * <li>whoever spawned the mob marked it already (the director, a familiar's mod): that mark stands;
 * <li>{@link FinalizeSpawnEvent}: by its spawn type (natural, spawner, structure, command and so on), see {@link #kindOf};
 * <li>{@link LivingConversionEvent}, {@link MobSplitEvent}, {@link BabyEntitySpawnEvent}: converted, split off or bred,
 *     with the entity it came from;
 * <li>{@link EntityJoinLevelEvent}, the fallback: an owner makes it the player's (or its summoner's), a golem built by a
 *     player is the player's; anything else stays unmarked and is counted as unknown.
 * </ol>
 * Each mob is counted once in its life: the gate leaves {@link #COUNTED} on it, which is saved with it and travels with
 * it to other dimensions, so a mob that joins again (a copy arriving from another dimension, a mount saved with its
 * player, a parrot hopping off a shoulder) is neither marked nor counted again. A mob read from a save as its chunk
 * loads is skipped too, counted or not: it came in before. Mobs placed while the world generates are marked as they are
 * finalized, kept in the new chunk with their mark, and counted when the finished chunk adds them to the level
 * (NeoForge does not flag those as loaded from disk).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SpawnGate {
    private static final Logger LOG = LogUtils.getLogger();

    /** The gate's id in the violation log and in its own log lines. */
    public static final ResourceLocation GUARD = ApocRaid.id("spawn_gate");

    private static final ResourceLocation SPLIT = cause("split");
    private static final ResourceLocation OWNED = cause("owner");
    private static final ResourceLocation BUILT = cause("player_built");
    private static final Map<MobSpawnType, ResourceLocation> SPAWN_TYPE_CAUSES = new EnumMap<>(MobSpawnType.class);
    private static final ResourceLocation CONVERSION;
    private static final ResourceLocation BREEDING;

    static {
        for (MobSpawnType type : MobSpawnType.values()) SPAWN_TYPE_CAUSES.put(type, cause(type.name().toLowerCase(Locale.ROOT)));
        CONVERSION = SPAWN_TYPE_CAUSES.get(MobSpawnType.CONVERSION);
        BREEDING = SPAWN_TYPE_CAUSES.get(MobSpawnType.BREEDING);
    }

    /** What came in since the server started. */
    private static final GateCounts ADMITTED = new GateCounts();

    /** A conversion that {@code LivingConversionEvent.Pre} let through; vanilla converts in the same tick. */
    private record Conversion(UUID from, EntityType<?> to, long gameTime) {}

    private static volatile @Nullable Conversion converting;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On mobs: the gate has counted this one. Saved with it (only when set), so it is counted once in its life. */
    public static final Supplier<AttachmentType<Boolean>> COUNTED = ATTACHMENTS.register("gate_counted",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL, counted -> counted).build());

    private SpawnGate() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /** Whether the gate has counted this mob already. */
    public static boolean counted(Entity entity) {
        return entity.hasData(COUNTED) && entity.getData(COUNTED);
    }

    /**
     * What a spawn type means as an origin. Patrols, raids and sieges ({@code EVENT}) are vanilla's own spawning, so
     * natural; the cause keeps the exact type. Types added by other mods are unknown.
     */
    public static Kind kindOf(MobSpawnType type) {
        return switch (type) {
            case NATURAL, CHUNK_GENERATION, PATROL, EVENT -> Kind.NATURAL;
            case STRUCTURE -> Kind.STRUCTURE;
            case SPAWNER, TRIAL_SPAWNER -> Kind.SPAWNER;
            case MOB_SUMMONED, JOCKEY, REINFORCEMENT, TRIGGERED, BREEDING -> Kind.SUMMONED;
            case CONVERSION -> Kind.CONVERTED;
            case BUCKET -> Kind.PLAYER;
            case SPAWN_EGG, DISPENSER, COMMAND -> Kind.COMMAND;
            default -> Kind.UNKNOWN;
        };
    }

    /** The mobs let in since the server started, by origin and mod. */
    public static GateCounts admitted() {
        return ADMITTED;
    }

    /** Whether the gate made this mark itself (rather than the mob's spawner). */
    public static boolean markedByGate(SpawnOrigin origin) {
        return origin.cause().filter(c -> c.getNamespace().equals(ApocRaid.MODID) && c.getPath().startsWith("gate/")).isPresent();
    }

    private static ResourceLocation cause(String path) {
        return ApocRaid.id("gate/" + path);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        // Cancelling the event only skips finalizeSpawn; the mob still comes in unless its spawn is cancelled.
        // As the world generates (possibly off the server thread) the mob is saved into its chunk with the mark, and joins
        // the level, not as loaded from disk, once the chunk is done; it is counted then.
        Mob mob = event.getEntity();
        if (event.isSpawnCancelled() || SpawnOrigin.marked(mob)) return;
        SpawnOrigin origin = fromSpawnType(event.getSpawnType(), mob, event.getSpawner());
        if (origin.kind() != Kind.UNKNOWN) SpawnOrigin.mark(mob, origin);
    }

    static SpawnOrigin fromSpawnType(MobSpawnType type, Mob mob, @Nullable Either<BlockEntity, Entity> spawner) {
        Kind kind = kindOf(type);
        if (kind == Kind.UNKNOWN) return SpawnOrigin.UNKNOWN;
        Optional<UUID> parent = Optional.empty();
        if (kind == Kind.CONVERTED) parent = convertedFrom(mob);
        else if (spawner != null) parent = spawner.right().map(Entity::getUUID); // a spawner minecart
        return new SpawnOrigin(kind, Optional.of(SPAWN_TYPE_CAUSES.get(type)), parent);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onConversionStarts(LivingConversionEvent.Pre event) {
        if (event.getEntity().level() instanceof ServerLevel level) {
            converting = new Conversion(event.getEntity().getUUID(), event.getOutcome(), level.getGameTime());
        }
    }

    /**
     * Vanilla posts this before the new mob joins (lightning) or after (most others); either way the mark ends up
     * converted, from the old mob. A conversion posted without the {@code Pre} event joins as unknown and is only
     * re-marked here, not counted again.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onConverted(LivingConversionEvent.Post event) {
        converting = null;
        if (!(event.getOutcome() instanceof Mob to) || to.level().isClientSide()) return;
        SpawnOrigin was = SpawnOrigin.get(to);
        if (was.kind() == Kind.CONVERTED && was.parent().isPresent()) return;
        if (SpawnOrigin.marked(to) && !markedByGate(was)) return;
        SpawnOrigin.mark(to, SpawnOrigin.of(Kind.CONVERTED, CONVERSION, event.getEntity().getUUID()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onSplit(MobSplitEvent event) {
        UUID parent = event.getParent().getUUID();
        for (Mob child : event.getChildren()) {
            if (!SpawnOrigin.marked(child)) SpawnOrigin.mark(child, SpawnOrigin.of(Kind.SUMMONED, SPLIT, parent));
        }
    }

    /** Bred by a player: the player's. Otherwise summoned, from one of its parents. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBred(BabyEntitySpawnEvent event) {
        AgeableMob child = event.getChild();
        if (child == null) return;
        SpawnOrigin was = SpawnOrigin.get(child);
        if (SpawnOrigin.marked(child) && !markedByGate(was)) return;
        Player player = event.getCausedByPlayer();
        SpawnOrigin.mark(child, player != null
                ? SpawnOrigin.of(Kind.PLAYER, BREEDING, player.getUUID())
                : SpawnOrigin.of(Kind.SUMMONED, BREEDING, event.getParentA().getUUID()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        // Read from a save as its chunk loads, or counted already (it joins again): it came in before.
        if (event.loadedFromDisk() || counted(mob)) return;
        SpawnOrigin origin = SpawnOrigin.get(mob);
        if (origin.kind() == Kind.UNKNOWN) {
            origin = inferred(mob);
            if (origin.kind() != Kind.UNKNOWN) SpawnOrigin.mark(mob, origin);
        } else if (origin.parent().isEmpty() && origin.kind() == Kind.SUMMONED && markedByGate(origin)) {
            // Summoners such as the evoker set the owner after finalizing their vexes.
            Optional<UUID> owner = ownerOf(mob);
            if (owner.isPresent()) {
                origin = new SpawnOrigin(origin.kind(), origin.cause(), owner);
                SpawnOrigin.mark(mob, origin);
            }
        }
        admit(mob, origin, level.dimension(), mob.position());
        mob.setData(COUNTED, true);
    }

    /** What the gate can tell about an unmarked mob as it joins. */
    private static SpawnOrigin inferred(Mob mob) {
        Optional<UUID> from = convertedFrom(mob);
        if (from.isPresent()) return SpawnOrigin.of(Kind.CONVERTED, CONVERSION, from.get());
        if (mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
            return SpawnOrigin.of(Kind.PLAYER, OWNED, owned.getOwnerUUID());
        }
        if (mob instanceof TraceableEntity traced && traced.getOwner() != null) {
            Entity owner = traced.getOwner();
            return SpawnOrigin.of(owner instanceof Player ? Kind.PLAYER : Kind.SUMMONED, OWNED, owner.getUUID());
        }
        if (mob instanceof IronGolem golem && golem.isPlayerCreated()) {
            return new SpawnOrigin(Kind.PLAYER, Optional.of(BUILT), Optional.empty());
        }
        return SpawnOrigin.UNKNOWN;
    }

    private static Optional<UUID> ownerOf(Mob mob) {
        if (mob instanceof TraceableEntity traced && traced.getOwner() != null) return Optional.of(traced.getOwner().getUUID());
        if (mob instanceof OwnableEntity owned) return Optional.ofNullable(owned.getOwnerUUID());
        return Optional.empty();
    }

    private static Optional<UUID> convertedFrom(Entity entity) {
        Conversion c = converting;
        if (c == null || c.to() != entity.getType() || !(entity.level() instanceof ServerLevel level) || level.getGameTime() != c.gameTime()) {
            return Optional.empty();
        }
        return Optional.of(c.from());
    }

    private static void admit(Mob mob, SpawnOrigin origin, ResourceKey<Level> dimension, Vec3 pos) {
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        ADMITTED.add(origin.kind(), type.getNamespace());
        if (!ApocConfig.violationLog()) return;
        LOG.info("[{}] {} came in as {} via {}{} at {} {}", GUARD, type, origin.kind().getSerializedName(),
                origin.cause().map(ResourceLocation::toString).orElse("no mark"),
                origin.parent().map(p -> " from " + p).orElse(""), dimension.location(), BlockPos.containing(pos).toShortString());
    }

    /** Before any level loads, so the spawn chunks' mobs count towards this run. */
    @SubscribeEvent
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        ADMITTED.clear();
    }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        converting = null;
        List<? extends String> exclusive = RaidConfig.exclusiveDimensions();
        if (!exclusive.isEmpty()) {
            LOG.warn("spawnGate.exclusiveDimensions names {}, but this version of apoc-raid only marks and records spawns; nothing is turned away yet",
                    exclusive);
        }
    }

    /** With the violation log on (load tests, audits), sums up what came in, by origin and mod. */
    @SubscribeEvent
    static void onServerStopping(ServerStoppingEvent event) {
        if (!ApocConfig.violationLog()) return;
        StringBuilder summary = new StringBuilder();
        ADMITTED.snapshot().forEach((key, n) -> summary.append("\n  ").append(key).append(": ").append(n));
        if (!summary.isEmpty()) LOG.info("[{}] Mobs let in since the server started, by origin/mod:{}", GUARD, summary);
    }
}
