package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * For tests: stands in for apoc-raid's director, which is not installed here. While {@link #listening}, it records each
 * call for help it is sent and grants {@link #grant} of each. With {@link #spawn} it also sends them, finalized as
 * {@link MobSpawnType#REINFORCEMENT} beside the caller, as the director does. Unlike the director it does not set them on
 * the call's target, so what leads them there is the caller's own call.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class TestDirector {
    static boolean listening;
    static boolean spawn;
    static int grant;
    static final List<ReinforcementEvent> CALLS = new ArrayList<>();
    static final List<Infected> SENT = new ArrayList<>();

    private TestDirector() {}

    static void start(int grant, boolean spawn) {
        CALLS.clear();
        SENT.clear();
        TestDirector.grant = grant;
        TestDirector.spawn = spawn;
        listening = true;
    }

    static void stop() {
        listening = false;
        CALLS.clear();
        SENT.clear();
    }

    @SubscribeEvent
    static void called(ReinforcementEvent event) {
        if (!listening) return;
        CALLS.add(event);
        int sent = 0;
        if (spawn) {
            for (int i = 0; i < grant; i++) {
                Infected s = InfectedTypes.SHAMBLER.get().create(event.level());
                if (s == null) continue;
                s.moveTo(event.pos().getX() + 2.5 + i, event.pos().getY(), event.pos().getZ() + 0.5, 0, 0);
                s.finalizeSpawn(event.level(), event.level().getCurrentDifficultyAt(s.blockPosition()), MobSpawnType.REINFORCEMENT, null);
                event.level().addFreshEntity(s);
                SENT.add(s);
                sent++;
            }
        } else {
            sent = grant;
        }
        event.setGranted(sent);
    }
}
