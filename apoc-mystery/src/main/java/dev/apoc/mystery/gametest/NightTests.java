package dev.apoc.mystery.gametest;

import dev.apoc.mystery.Actor;
import dev.apoc.mystery.Mystery;
import dev.apoc.mystery.Night;
import dev.apoc.mystery.Passage;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Mystery.ID)
@PrefixGameTestTemplate(false)
public final class NightTests {
    @GameTest(template = "gametest/room")
    public static void theFaceSurvivesAReload(GameTestHelper h) {
        Actor actor = h.spawn(Mystery.ACTOR.get(), 2,1,2);
        UUID face = UUID.randomUUID();
        actor.mask(2, face);
        CompoundTag tag = actor.saveWithoutId(new CompoundTag());
        Actor other = Mystery.ACTOR.get().create(h.getLevel());
        other.load(tag);
        h.assertTrue(other.face() == 2 && other.model().orElseThrow().equals(face), "lost the borrowed face");
        other.mask(1, face);
        h.assertTrue(other.model().isEmpty(), "blank face still has a skin");
        h.succeed();
    }

    @SuppressWarnings("removal")
    @GameTest(template = "gametest/room")
    public static void steppingOffAndMissingTicksBothResetBoarding(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        var marker = EntityType.MARKER.create(level);
        BlockPos deck = h.absolutePos(new BlockPos(3,1,3));
        marker.moveTo(Vec3.atBottomCenterOf(deck.offset(-53,8,-26)));
        var state = marker.getPersistentData();
        state.putLong("Start", level.getGameTime() - 100);
        state.putUUID("Face", player.getUUID());
        var key = player.getStringUUID();
        state.put(key, new CompoundTag());
        var one = state.getCompound(key);
        player.moveTo(Vec3.atBottomCenterOf(deck));
        Night.perform(level, marker, List.of(player));
        h.assertTrue(one.getString("Where").equals("RAFT") && one.getLong("Since") == 100, "not on deck");
        state.putLong("Start", level.getGameTime() - 105);
        Night.perform(level, marker, List.of(player));
        h.assertTrue(one.getLong("Since") == 100, "lost continuous boarding");
        state.putLong("Start", level.getGameTime() - 350);
        Night.perform(level, marker, List.of(player));
        h.assertTrue(one.getLong("Since") == 350, "offline time counted");
        player.moveTo(Vec3.atBottomCenterOf(deck.above()));
        state.putLong("Start", level.getGameTime() - 355);
        Night.perform(level, marker, List.of(player));
        h.assertTrue(one.getString("Where").equals("BANK"), "jump kept boarding");
        state.putLong("Start", level.getGameTime() - Passage.LIMIT);
        Night.perform(level, marker, List.of(player));
        h.assertTrue(marker.getTags().contains("apoc_mystery.finished"), "did not time out");
        h.succeed();
    }
}
