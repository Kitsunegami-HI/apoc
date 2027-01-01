package dev.apoc.mystery.gametest;

import dev.apoc.mystery.Actor;
import dev.apoc.mystery.Guide;
import dev.apoc.mystery.Landmark;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    @SuppressWarnings("removal")
    @GameTest(template = "gametest/room")
    public static void mapsWaitForSpaceAndKeepPrivateNames(GameTestHelper h) {
        var level=h.getLevel();
        var first=h.makeMockServerPlayerInLevel();
        var other=h.makeMockServerPlayerInLevel();
        var marker=EntityType.MARKER.create(level);
        BlockPos gate=h.absolutePos(new BlockPos(3,1,3));
        marker.moveTo(Vec3.atBottomCenterOf(gate.offset(0,0,-53)));
        first.moveTo(Vec3.atBottomCenterOf(gate));
        other.moveTo(Vec3.atBottomCenterOf(gate));
        for (int i=0;i<36;i++) first.getInventory().setItem(i,new ItemStack(Items.STONE,64));
        Night.perform(level,marker,List.of(first,other));
        h.assertTrue(first.getInventory().countItem(Items.STONE)==36*64,"inventory overwritten");
        h.assertTrue(other.getInventory().countItem(Guide.PAPER.get())==1,"no paper at gate");
        first.getInventory().setItem(7,ItemStack.EMPTY);
        first.moveTo(Vec3.atBottomCenterOf(gate.offset(-34,0,-104)));
        Night.perform(level,marker,List.of(first,other));
        Night.perform(level,marker,List.of(first,other));
        h.assertTrue(first.getInventory().countItem(Guide.PAPER.get())==1,"wrong count on retry");
        var data=marker.getPersistentData();
        h.assertTrue((data.getCompound(first.getStringUUID()).getInt("Notes") & Landmark.SHEN.bit())!=0,"no shoe note");
        h.assertTrue(data.getCompound(other.getStringUUID()).getInt("Names")==Landmark.INITIAL,"leaked clue");
        first.moveTo(Vec3.atBottomCenterOf(gate.offset(0,-10,-62)));
        Night.perform(level,marker,List.of(first,other));
        h.assertTrue((data.getCompound(first.getStringUUID()).getInt("Names") & Landmark.STREAM.bit())!=0,"no river");
        h.assertTrue(data.getCompound(other.getStringUUID()).getInt("Names")==Landmark.INITIAL,"leaked route");
        h.succeed();
    }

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
