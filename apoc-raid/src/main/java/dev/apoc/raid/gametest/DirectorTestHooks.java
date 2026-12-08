package dev.apoc.raid.gametest;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.Director;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.monster.Skeleton;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;

/**
 * What the director's GameTests switch on for a moment, as another mod would: refusing the director's spots, putting a
 * jockey on what it spawns, and noting every mob that joins. Each test turns its switch off again in the same tick, or
 * in its own batch.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class DirectorTestHooks {
    /** Refuse every spot the director asks about (PositionCheck FAIL). */
    static boolean refuseDirectorSpots;
    /** Put a director monster on a chicken (added at once, as vanilla's chicken jockey) with a skeleton on its back. */
    static boolean makeJockeys;
    private static @Nullable List<Mob> joined;

    private DirectorTestHooks() {}

    static void recordJoins() {
        joined = new ArrayList<>();
    }

    /** The mobs that joined since {@link #recordJoins}; stops recording. */
    static List<Mob> stopRecording() {
        List<Mob> out = joined == null ? List.of() : joined;
        joined = null;
        return out;
    }

    @SubscribeEvent
    static void refuse(MobSpawnEvent.PositionCheck event) {
        if (refuseDirectorSpots && SpawnOrigin.get(event.getEntity()).equals(Director.ORIGIN)) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    @SubscribeEvent
    static void jockey(FinalizeSpawnEvent event) {
        Mob mob = event.getEntity();
        if (!makeJockeys || !SpawnOrigin.get(mob).equals(Director.ORIGIN) || !(event.getLevel() instanceof ServerLevel level)) return;
        Chicken chicken = EntityType.CHICKEN.create(level);
        Skeleton rider = EntityType.SKELETON.create(level);
        if (chicken == null || rider == null) return;
        chicken.moveTo(mob.getX(), mob.getY(), mob.getZ(), 0, 0);
        chicken.setChickenJockey(true);
        mob.startRiding(chicken, true);
        level.addFreshEntity(chicken);
        rider.moveTo(mob.getX(), mob.getY(), mob.getZ(), 0, 0);
        rider.startRiding(mob, true);
    }

    @SubscribeEvent
    static void record(EntityJoinLevelEvent event) {
        if (joined != null && event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Mob mob) joined.add(mob);
    }
}
