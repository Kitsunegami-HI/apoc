package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Death to ash and what the player is told along the way (design doc, mobs: no health bar; the core's glow brightens,
 * a shattered core crumbles from head to foot within vanilla's dying time, by apoc-fx's dissolve). The picture itself is
 * checked by eye ({@code -PmobsScenes}); these check what the server decides, syncs and hands to apoc-fx, and when.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class AshGameTests {
    private AshGameTests() {}

    /** Clients see how much core is left: after one sword blow to it, a quarter. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theCoreLeftIsSynced(GameTestHelper h) {
        Infected t = AnatomyGameTests.target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 1, 4.5));
        try {
            h.assertTrue(t.coreLeft() == 1, "a whole core shows " + t.coreLeft());
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
            h.assertTrue(Math.abs(t.coreLeft() - 0.25F) < 1e-4, "after one blow the core shows " + t.coreLeft() + ", not 0.25");
            h.assertFalse(t.isShattered(), "one blow shattered it");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** A shattered core: clients are told, it crumbles at once, and it is gone within vanilla's dying time. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void aShatteredCoreCrumbles(GameTestHelper h) {
        Infected t = AnatomyGameTests.target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 1, 4.5));
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(t.isDeadOrDying() && t.isShattered(), "the core did not shatter");
        h.runAfterDelay(1, () -> h.assertTrue(Ash.dissolving(t), "a shattered body is not dissolving at once"));
        h.runAfterDelay(Ash.DYING_TICKS + 2, () -> {
            h.assertTrue(t.isRemoved(), "still there after vanilla's dying time");
            h.assertFalse(Ash.crumbling(t), "still crumbling once it is gone");
            h.succeed();
        });
    }

    /** A body killed without the core: not shattered, it falls first and then crumbles, gone in the same time. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void aBodyDeathFallsThenCrumbles(GameTestHelper h) {
        Infected t = AnatomyGameTests.target(h, Archetype.RUNNER);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 1, 4.5));
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            for (int i = 0; i < 3 && t.isAlive(); i++) AnatomyGameTests.strike(h, p, t, e -> AnatomyGameTests.onBody(e, 0, 1.1, 0.3), true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(t.isDeadOrDying() && !t.isShattered(), "the runner did not die by the body alone");
        h.assertTrue(Ash.crumbling(t), "a body death is not set to crumble");
        h.assertFalse(Ash.dissolving(t), "a body death dissolves before it has fallen");
        h.runAfterDelay(Ash.FALL_TICKS - 2, () -> h.assertFalse(Ash.dissolving(t), "it dissolves while still falling"));
        h.runAfterDelay(Ash.FALL_TICKS + 2, () -> h.assertTrue(Ash.dissolving(t), "it has fallen and does not dissolve"));
        h.runAfterDelay(Ash.DYING_TICKS + 2, () -> {
            h.assertTrue(t.isRemoved() && !Ash.crumbling(t), "still there after vanilla's dying time");
            h.succeed();
        });
    }
}
