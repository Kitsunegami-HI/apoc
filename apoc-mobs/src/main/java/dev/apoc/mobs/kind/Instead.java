package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import dev.apoc.mobs.threat.Threat;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * What comes where the game would have put one of its own monsters: {@code data/<namespace>/apoc_mobs/instead/<name>.json}.
 * Only those it spawns by itself, in the dark or for a village's siege; not a spawner's, a structure's, an egg's, a
 * command's, nor another mod's that says whose they are ({@link SpawnOrigin}).
 *
 * @param entities  the entity types it stands in for
 * @param with      what comes, of those the threat level there allows
 * @param otherwise what comes when it allows none; nothing if this is not given
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public record Instead(List<ResourceLocation> entities, List<Entry> with, Optional<ResourceLocation> otherwise) {
    /**
     * @param weight how often, against the others
     * @param from   the least threat level it comes at
     */
    public record Entry(ResourceLocation entity, int weight, float from) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("entity").forGetter(Entry::entity),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Entry::weight),
                Codec.floatRange(0, 100).optionalFieldOf("from", 0F).forGetter(Entry::from)
        ).apply(i, Entry::new));
    }

    public static final Codec<Instead> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Instead::entities),
            Entry.CODEC.listOf().optionalFieldOf("with", List.of()).forGetter(Instead::with),
            ResourceLocation.CODEC.optionalFieldOf("otherwise").forGetter(Instead::otherwise)
    ).apply(i, Instead::new));

    public static final ByEntity<Instead> ALL = new ByEntity<>("apoc_mobs/instead", CODEC, Instead::entities);

    /** What comes at this threat level, or null for nothing. */
    public @Nullable ResourceLocation draw(float threat, Predicate<ResourceLocation> installed, RandomSource random) {
        List<Entry> may = with.stream().filter(e -> threat >= e.from() && installed.test(e.entity())).toList();
        int roll = may.isEmpty() ? 0 : random.nextInt(may.stream().mapToInt(Entry::weight).sum());
        for (Entry e : may) if ((roll -= e.weight()) < 0) return e.entity();
        return otherwise.filter(installed).orElse(null);
    }

    @SubscribeEvent
    static void joins(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        MobSpawnType how = mob.getSpawnType();
        if (how != MobSpawnType.NATURAL && how != MobSpawnType.EVENT) return;
        SpawnOrigin.Kind whose = SpawnOrigin.get(mob).kind();
        if (whose != SpawnOrigin.Kind.UNKNOWN && whose != SpawnOrigin.Kind.NATURAL) return;
        Instead instead = ALL.of(mob.getType());
        if (instead == null) return;
        event.setCanceled(true);
        ResourceLocation id = instead.draw(Threat.forSpawn(level, mob.blockPosition()), BuiltInRegistries.ENTITY_TYPE::containsKey, level.random);
        if (id == null || !(BuiltInRegistries.ENTITY_TYPE.get(id).create(level) instanceof Mob one)) return;
        one.moveTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), 0);
        // Taller than a spider: where it does not fit, none comes.
        if (!level.noCollision(one)) return;
        EventHooks.finalizeMobSpawn(one, level, level.getCurrentDifficultyAt(one.blockPosition()), how, null);
        level.addFreshEntityWithPassengers(one);
    }
}
