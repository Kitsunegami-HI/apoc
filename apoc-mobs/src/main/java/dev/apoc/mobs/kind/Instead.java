package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.threat.Threat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What comes where the game would have put one of its own monsters: {@code data/<namespace>/apoc_mobs/instead/<name>.json}.
 * Only those it spawns by itself, in the dark or for a village's siege; not a spawner's, an egg's, a command's, nor another
 * mod's that says whose they are ({@link SpawnOrigin}); a structure's only if the file says so.
 *
 * @param entities   the entity types it stands in for
 * @param with       what comes, of those the threat level there allows
 * @param otherwise  what comes when it allows none; nothing if this is not given
 * @param structures whether for those a structure has with it, too: what comes stays as they would have
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public record Instead(List<ResourceLocation> entities, List<Entry> with, Optional<ResourceLocation> otherwise, boolean structures) {
    /**
     * @param weight how often, against the others
     * @param from   the least threat level it comes at
     * @param waters in what water it comes
     * @param apart  how far from any other of its kind it is, in blocks
     */
    public record Entry(ResourceLocation entity, int weight, float from, Waters waters, int apart) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("entity").forGetter(Entry::entity),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Entry::weight),
                Codec.floatRange(0, 100).optionalFieldOf("from", 0F).forGetter(Entry::from),
                Waters.CODEC.optionalFieldOf("waters", Waters.ANY).forGetter(Entry::waters),
                Codec.intRange(0, 256).optionalFieldOf("apart", 0).forGetter(Entry::apart)
        ).apply(i, Entry::new));

        /** Whether it may come at {@code at}, whatever the threat. */
        public boolean fits(ServerLevel level, BlockPos at) {
            return waters.are(level, at) && (apart == 0 || level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(apart),
                    one -> BuiltInRegistries.ENTITY_TYPE.getKey(one.getType()).equals(entity) && one.blockPosition().closerThan(at, apart)).isEmpty());
        }
    }

    public static final Codec<Instead> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Instead::entities),
            Entry.CODEC.listOf().optionalFieldOf("with", List.of()).forGetter(Instead::with),
            ResourceLocation.CODEC.optionalFieldOf("otherwise").forGetter(Instead::otherwise),
            Codec.BOOL.optionalFieldOf("structures", false).forGetter(Instead::structures)
    ).apply(i, Instead::new));

    public static final ByEntity<Instead> ALL = new ByEntity<>("apoc_mobs/instead", CODEC, Instead::entities);

    /** Those of structures whose place something else is to take. They come with their chunk, which is not all there yet. */
    private static final List<Mob> FROM_STRUCTURES = new ArrayList<>();

    /** What comes at this threat level, or null for nothing. */
    public @Nullable ResourceLocation draw(float threat, Predicate<ResourceLocation> installed, RandomSource random) {
        return draw(threat, installed, e -> true, random);
    }

    /** The same, of those only that {@code fits} there. */
    private @Nullable ResourceLocation draw(float threat, Predicate<ResourceLocation> installed, Predicate<Entry> fits, RandomSource random) {
        List<Entry> may = with.stream().filter(e -> threat >= e.from() && installed.test(e.entity()) && fits.test(e)).toList();
        int roll = may.isEmpty() ? 0 : random.nextInt(may.stream().mapToInt(Entry::weight).sum());
        for (Entry e : may) if ((roll -= e.weight()) < 0) return e.entity();
        return otherwise.filter(installed).orElse(null);
    }

    @SubscribeEvent
    static void joins(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        MobSpawnType how = mob.getSpawnType();
        if (how == MobSpawnType.STRUCTURE) {
            Instead instead = ALL.of(mob.getType());
            // Again when it is read from the disk: the server may have stopped before its turn came.
            if (instead != null && instead.structures()) FROM_STRUCTURES.add(mob);
            return;
        }
        if (event.loadedFromDisk() || how != MobSpawnType.NATURAL && how != MobSpawnType.EVENT) return;
        SpawnOrigin.Kind whose = SpawnOrigin.get(mob).kind();
        if (whose != SpawnOrigin.Kind.UNKNOWN && whose != SpawnOrigin.Kind.NATURAL) return;
        Instead instead = ALL.of(mob.getType());
        if (instead == null) return;
        event.setCanceled(true);
        instead.comes(level, mob, how);
    }

    @SubscribeEvent
    static void fromStructures(ServerTickEvent.Post event) {
        if (FROM_STRUCTURES.isEmpty()) return;
        FROM_STRUCTURES.removeIf(mob -> {
            if (mob.isRemoved()) return true;
            if (!(mob.level() instanceof ServerLevel level) || !level.isPositionEntityTicking(mob.blockPosition())) return false;
            Instead instead = ALL.of(mob.getType());
            if (instead == null) return true;
            Mob one = instead.comes(level, mob, MobSpawnType.STRUCTURE);
            if (one != null && mob.isPersistenceRequired()) one.setPersistenceRequired();
            mob.discard();
            return true;
        });
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        FROM_STRUCTURES.clear();
    }

    /** What comes for {@code mob} takes its place; null if nothing does. */
    private @Nullable Mob comes(ServerLevel level, Mob mob, MobSpawnType how) {
        ResourceLocation id = draw(Threat.forSpawn(level, mob.blockPosition()), BuiltInRegistries.ENTITY_TYPE::containsKey, e -> e.fits(level, mob.blockPosition()), level.random);
        if (id == null || !(BuiltInRegistries.ENTITY_TYPE.get(id).create(level) instanceof Mob one)) return null;
        one.moveTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), 0);
        if (how == MobSpawnType.NATURAL && one instanceof WaterInfected of) of.joinOthers(level);
        // Taller than a spider: where it does not fit, none comes.
        if (!level.noCollision(one)) return null;
        EventHooks.finalizeMobSpawn(one, level, level.getCurrentDifficultyAt(one.blockPosition()), how, null);
        level.addFreshEntityWithPassengers(one);
        return one;
    }
}
