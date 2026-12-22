package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Echo;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** The echo: nothing to see, and then the air giving where a shot, and after it a step, made beside the camera is heard again before it. */
final class EchoScenes {
    /** As its kind's file has it; a scene is timed before there is a level to ask. */
    private static final int DELAY = 240;

    private EchoScenes() {}

    private static void heard(ServerLevel level, SoundEvent sound, float volume) {
        level.playSound(null, AnomalyScenes.X + 0.5, AnomalyScenes.Y, AnomalyScenes.Z + 4.5, sound, SoundSource.PLAYERS, volume, 1);
    }

    static List<Scene> all() {
        return List.of(
                new Scene("still", level -> {
                    AnomalyEntity one = AnomalyEntity.of(level, ApocAnomaly.id("echo"), new Vec3(AnomalyScenes.X + 0.5, AnomalyScenes.Y + 1, AnomalyScenes.Z + 0.5), Placement.NONE, null);
                    level.addFreshEntity(one);
                    if (Echo.of(one).orElseThrow().delay() != DELAY) throw new IllegalStateException("the echo's delay is not " + DELAY);
                    AnomalyScenes.stand(level, 0.5, 0, 4.5, 180, 4);
                }, 40),
                new Scene("shot", level -> heard(level, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1), DELAY + 5),
                new Scene("shot_after", level -> {}, 4),
                new Scene("step", level -> heard(level, SoundEvents.STONE_STEP, 0.15f), DELAY + 5),
                new Scene("still_again", level -> {}, 30));
    }
}
