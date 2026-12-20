package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.CeilingRails;
import dev.apoc.mobs.bandit.Gunhand;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Prepper Bunker Ceiling-Rail Juggernaut ("Rail-Hung" Old Greg, {@code apoc_mobs:greg}) GameTests:
 * tier stats/gear/egg, strict powered overhead rail traversal with {@code dy = ±1} doorway steps,
 * corner-trapping on severed/broken rails, motor shutoff complete immobilization + turn-rate cap
 * (with power restoration), and periodic/cover-flush launcher sidearm volley switching.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class PrepperJuggernautGameTests {
    private static final ResourceLocation GREG = ApocMobs.id("greg");
    private static final ResourceLocation RAIL_WALKER = ApocMobs.id("gametest/rail_walker");
    private static final long NOON = 6000;

    private PrepperJuggernautGameTests() {}

    /** Helper: places a stand-in ceiling rail block ({@code IRON_TRAPDOOR}) with given {@code powered} state. */
    private static void setRail(GameTestHelper h, int x, int y, int z, boolean powered) {
        CeilingRails.setRailBlockForTests(Blocks.IRON_TRAPDOOR);
        BlockState state = Blocks.IRON_TRAPDOOR.defaultBlockState()
                .setValue(BlockStateProperties.HALF, Half.TOP)
                .setValue(BlockStateProperties.OPEN, false)
                .setValue(BlockStateProperties.POWERED, powered);
        h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static BlockPos localPos(GameTestHelper h, BlockPos world) {
        return world.subtract(h.absolutePos(BlockPos.ZERO));
    }

    /** Old Greg is a boss of his tier: 100 HP, knockback-immune, unpushable, narrow 85° FOV, 4 armour pieces, rail & volley, spawn egg. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void heIsWhatHisTierSays(GameTestHelper h) {
        Bandit g = BossGameTests.boss(h, new Vec3(8.5, 0, 8.5), GREG);
        h.assertTrue(g.getType() == Bandits.BOSS.get() && g.getType().is(ApocTags.Entities.BOSS), "not a boss: " + g.getType());
        h.assertTrue(g.getType().is(ApocTags.Entities.LEAVES_CORPSE), "leaves no corpse");
        h.assertTrue(ApocMobs.id("textures/entity/boss/greg.png").equals(g.ownSkin()), "wrong skin: " + g.ownSkin());
        h.assertTrue(g.getName().getContents() instanceof TranslatableContents t && t.getKey().equals("boss.apoc_mobs.greg"),
                "wrong name: " + g.getName());
        h.assertTrue(g.getMaxHealth() == 100F && g.getHealth() == 100F, "expected 100 HP, got " + g.getMaxHealth());
        h.assertTrue(Math.abs(g.getAttributeBaseValue(Attributes.KNOCKBACK_RESISTANCE) - 1.0) < 1e-6, "not knockback-immune");
        h.assertTrue(!g.isPushable(), "rail-bound boss must not be pushable");
        h.assertTrue(Math.abs(g.tier().sensing().fov() - 85.0) < 1e-6, "expected 85° helmet slit FOV, got " + g.tier().sensing().fov());
        h.assertTrue(g.tier().fighting().pinnedAt() == 1.0F && !g.tier().fighting().rushes(), "tactics/greg failed to load");
        h.assertTrue(g.tier().rail().isPresent(), "missing rail config");
        h.assertTrue(g.tier().sidearm().flatMap(BanditTier.Sidearm::volley).isPresent(), "missing sidearm volley config");
        h.assertTrue(g.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET), "expected fallback netherite helmet");
        h.assertTrue(g.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE), "expected fallback netherite chestplate");
        h.assertTrue(g.getItemBySlot(EquipmentSlot.LEGS).is(Items.IRON_LEGGINGS), "expected fallback iron leggings");
        h.assertTrue(g.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS), "expected fallback iron boots");
        h.assertTrue(g.getMainHandItem().is(Items.CROSSBOW), "expected fallback primary crossbow");
        h.assertTrue(g.stowed().is(Items.CROSSBOW), "expected stowed fallback launcher crossbow");

        ItemStack egg = Bandits.bossEgg("greg");
        h.assertTrue(egg.getItem() instanceof SpawnEggItem, "not a spawn egg");
        CompoundTag data = egg.getOrDefault(DataComponents.ENTITY_DATA, CustomData.EMPTY).copyTag();
        h.assertTrue(GREG.toString().equals(data.getString("tier")), "egg tier mismatch: " + data);
        h.assertTrue(egg.getHoverName().getContents() instanceof TranslatableContents tc
                && tc.getKey().equals("item.apoc_mobs.boss_spawn_egg.of"), "egg name mismatch: " + egg.getHoverName());
        SquadBossGameTests.gone(g);
        h.succeed();
    }

    /**
     * Slides strictly under an L-shaped powered ceiling rail track including a {@code dy = +1} doorway step
     * ({@code y = 2 -> y = 3}) toward a foe around the bend, never cutting diagonally across un-railed floor.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "greg-rail-bend", timeoutTicks = 180)
    public static void slidesStrictlyAlongPoweredRailAndStepsDoorway(GameTestHelper h) {
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        // L-shaped track: West leg along z = 2, x = 2..11 at y = 2 (3-tall corridor),
        // stepping up dy = +1 at corner (11, 2) -> (12, 3) into a 4-tall hall along x = 12, z = 2..12 at y = 3.
        for (int x = 2; x <= 11; x++) setRail(h, x, 2, 2, true);
        for (int z = 2; z <= 12; z++) setRail(h, 12, 3, z, true);
        // Sightline blocker across the open diagonal so he must slide round the L-bend past z = 7 to see the foe.
        for (int x = 3; x <= 11; x++) {
            for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 7), Blocks.STONE);
        }

        Bandit g = BossGameTests.boss(h, new Vec3(2.5, 0, 2.5), RAIL_WALKER);
        ServerPlayer foe = TestPlayers.fighter(h, new Vec3(9.5, 0, 12.5));
        g.setTarget(foe);
        boolean[] everOffRail = {false};

        h.startSequence()
                .thenWaitUntil(() -> {
                    if (CeilingRails.findForBandit(g) == null) everOffRail[0] = true;
                    BlockPos local = localPos(h, g.blockPosition());
                    h.assertTrue(local.getX() == 12 && local.getZ() >= 7,
                            "did not slide around L-bend & dy=+1 doorway onto high hall rail; at " + local + ", attachDy=" + g.railAttachDy());
                })
                .thenExecute(() -> {
                    h.assertTrue(!everOffRail[0], "boss stepped off overhead ceiling rail onto un-railed ground");
                    h.assertTrue(g.railAttachDy() > 2.5F, "expected 4-tall hall rail attachDy > 2.5, got " + g.railAttachDy());
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(foe);
                    SquadBossGameTests.gone(g);
                })
                .thenSucceed();
    }

    /** Breaking/severing an intermediate rail tile traps the boss inside his remaining 2-tile powered stub. */
    @GameTest(template = MobsGameTests.ARENA, batch = "greg-rail-trap", timeoutTicks = 120)
    public static void brokenOrMissingRailTrapsHimInStub(GameTestHelper h) {
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        // 2-tile powered corner stub at x = 2..3, z = 8; 2-block gap at x = 4..5; remaining track at x = 6..13.
        for (int x = 2; x <= 3; x++) setRail(h, x, 2, 8, true);
        for (int x = 6; x <= 13; x++) setRail(h, x, 2, 8, true);

        Bandit g = BossGameTests.boss(h, new Vec3(2.5, 0, 8.5), RAIL_WALKER);
        ServerPlayer foe = TestPlayers.fighter(h, new Vec3(13.5, 0, 8.5));
        g.setTarget(foe);

        h.startSequence()
                .thenIdle(55)
                .thenExecute(() -> {
                    BlockPos local = localPos(h, g.blockPosition());
                    h.assertTrue(local.getX() >= 2 && local.getX() <= 3 && local.getZ() == 8,
                            "boss escaped severed 2-tile powered stub to " + local);
                    h.assertTrue(CeilingRails.findForBandit(g) != null, "boss lost overhead rail lock in stub");
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(foe);
                    SquadBossGameTests.gone(g);
                })
                .thenSucceed();
    }

    /**
     * Motor shutoff ({@code powered = false}) freezes movement completely and caps yaw rotation to {@code 1.5°/tick}
     * ({@code 30°/s}), preventing him from spinning around to shoot a flanking player behind him; restoring power frees him.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "greg-rail-power", timeoutTicks = 160)
    public static void motorShutoffImmobilizesAndCapsTurnRate(GameTestHelper h) {
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        List<BlockPos> track = new ArrayList<>();
        for (int z = 3; z <= 12; z++) {
            setRail(h, 8, 2, z, false);
            track.add(new BlockPos(8, 2, z));
        }

        Bandit g = BossGameTests.boss(h, new Vec3(8.5, 0, 4.5), RAIL_WALKER);
        g.setYRot(180F);
        g.setYHeadRot(180F);
        g.setYBodyRot(180F);
        g.yRotO = 180F;
        g.yHeadRotO = 180F;
        g.yBodyRotO = 180F;
        Vec3 startPos = g.position();
        ServerPlayer foe = TestPlayers.fighter(h, new Vec3(8.5, 0, 10.5)); // 6 blocks directly behind him (yaw 0)
        g.setTarget(foe);
        AABB box = new AABB(h.absoluteVec(new Vec3(1, 0, 1)), h.absoluteVec(new Vec3(15, 5, 15)));

        h.startSequence()
                .thenIdle(35)
                .thenExecute(() -> {
                    double moved = Math.hypot(g.getX() - startPos.x, g.getZ() - startPos.z);
                    h.assertTrue(moved < 0.05, "unpowered boss moved " + moved + " blocks");
                    h.assertTrue(g.isRailParalyzed(), "boss should report paralyzed when unpowered");
                    h.assertTrue(g.railAttachDy() > 1.8F, "unpowered boss should still hang from rail; dy=" + g.railAttachDy());
                    float turned = Math.abs(Mth.wrapDegrees(g.getYHeadRot() - 180F));
                    h.assertTrue(turned > 15F && turned <= 58F,
                            "expected crippled yaw turn in (15, 58] deg over 35 ticks, got " + turned);
                    h.assertTrue(g.hands().doing() != Gunhand.Doing.FIRING || h.getLevel().getEntitiesOfClass(Arrow.class, box).isEmpty(),
                            "paralyzed boss should not spin around and shoot behind himself");
                    // Restore motor power to the overhead track.
                    for (BlockPos p : track) setRail(h, p.getX(), p.getY(), p.getZ(), true);
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(!g.isRailParalyzed(), "boss remained paralyzed after power restored");
                    double moved = Math.hypot(g.getX() - startPos.x, g.getZ() - startPos.z);
                    float toFoe = Math.abs(Mth.wrapDegrees(g.getYHeadRot() - 0F));
                    h.assertTrue(moved > 0.8 || toFoe < 35F,
                            "restored boss neither moved nor turned toward foe: moved=" + moved + ", headDelta=" + toFoe);
                })
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(foe);
                    SquadBossGameTests.gone(g);
                })
                .thenSucceed();
    }

    /**
     * Launcher volley swaps from primary to stowed sidearm against a mid-range hidden foe ({@code >= 7} blocks),
     * fires 1 volley shot, and automatically swaps back to primary; a close foe inside {@code min_range} keeps primary out.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "greg-rail-volley", timeoutTicks = 160)
    public static void launcherVolleyDrawsSidearmAtMidRangeAndStowsBack(GameTestHelper h) {
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        setRail(h, 2, 2, 8, true);
        // Wall 8 blocks away hiding the foe at x = 13 while leaving > 4 blocks of muzzle clearance in front of the boss.
        for (int z = 6; z <= 10; z++) {
            for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(10, y, z), Blocks.STONE);
        }

        Bandit g = BossGameTests.boss(h, new Vec3(2.5, 0, 8.5), RAIL_WALKER);
        ServerPlayer foe = TestPlayers.fighter(h, new Vec3(13.5, 0, 8.5)); // 11 blocks away behind wall
        g.setTarget(foe);
        boolean[] drewLauncher = {false};

        h.startSequence()
                .thenWaitUntil(() -> {
                    if (g.sidearmOut()) drewLauncher[0] = true;
                    h.assertTrue(drewLauncher[0], "boss never drew launcher sidearm against hidden mid-range foe");
                })
                .thenWaitUntil(() -> h.assertTrue(!g.sidearmOut(), "boss did not stow launcher back to primary after volley"))
                .thenExecute(() -> {
                    // Move foe inside min_range (4 blocks) and ensure launcher stays stowed.
                    for (int z = 6; z <= 10; z++) {
                        for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(10, y, z), Blocks.AIR);
                    }
                    Vec3 close = h.absoluteVec(new Vec3(6.5, 0, 8.5));
                    foe.teleportTo(close.x, close.y, close.z);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(!g.sidearmOut(), "boss drew explosive launcher sidearm inside min_range");
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(foe);
                    SquadBossGameTests.gone(g);
                })
                .thenSucceed();
    }
}
