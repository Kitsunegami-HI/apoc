package dev.apoc.meme.gametest;

import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.Gunner;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMeme.MODID)
@PrefixGameTestTemplate(false)
public final class GunnerTests {
    @SuppressWarnings("removal")
    @GameTest(template = "gametest/range", timeoutTicks = 1240)
    public static void deploy_spin_fire_and_leave(GameTestHelper h) {
        BlockPos origin = new BlockPos(16, 2, 16);
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++)
            h.setBlock(origin.offset(x, -1, z), Blocks.STONE);
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        var at = Vec3.atBottomCenterOf(h.absolutePos(origin));
        player.teleportTo(at.x, at.y, at.z - 3);
        var item = ApocMeme.GUNNER_ITEM.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var hit = new BlockHitResult(at, Direction.UP, h.absolutePos(origin.below()), false);
        var use = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(item.useOn(use).consumesAction() && !item.isEmpty(), "creative placement");
        Gunner g = h.findOneEntity(ApocMeme.GUNNER.get());
        h.assertTrue(!g.isAttackable() && !g.canBeHitByProjectile() && !g.isPickable()
                && !g.hurt(h.getLevel().damageSources().generic(), 100), "untouchable gunner");
        var cow = h.spawnWithNoFreeWill(EntityType.COW, origin.east(3));
        var pig = h.spawnWithNoFreeWill(EntityType.PIG, origin.west(3));
        var outside = h.spawnWithNoFreeWill(EntityType.COW, origin.offset(8, 0, 8));
        var victims = List.of(player, cow, pig);
        h.runAfterDelay(49, () -> h.assertTrue(victims.stream().allMatch(e -> e.isAlive()), "early shot"));
        for (int i = 0; i < 3; i++) {
            int expected = i + 1;
            h.runAfterDelay(50 + i, () -> {
                long dead = victims.stream().filter(e -> !e.isAlive()).count();
                h.assertTrue(dead == expected, "at age " + g.age() + " expected " + expected + " deaths, got " + dead);
                h.assertTrue(outside.isAlive(), "range must be spherical");
            });
        }
        h.runAfterDelay(55, () -> {
            h.assertTrue(g.getY() > at.y && g.position().subtract(at).horizontalDistance() > .1, "no lateral hop");
            var late = h.spawnWithNoFreeWill(EntityType.CHICKEN, origin);
            h.runAfterDelay(4, () -> h.assertTrue(!late.isAlive(), "no new targets"));
        });
        h.runAfterDelay(1199, () -> h.assertTrue(!g.isRemoved(), "expired too early"));
        h.runAfterDelay(1200, () -> {
            h.assertTrue(g.isRemoved() && h.getEntities(ApocMeme.GUNNER.get()).isEmpty(), "still present");
            h.assertTrue(Gunner.departure().getStyle().getColor().getValue() == ChatFormatting.YELLOW.getColor(),
                    "departure must be yellow");
            h.succeed();
        });
    }
}
