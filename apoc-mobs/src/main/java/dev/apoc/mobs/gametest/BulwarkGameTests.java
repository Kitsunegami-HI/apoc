package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.BulwarkBlow;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.entity.Bulwark;
import dev.apoc.mobs.entity.BulwarkPart.Place;
import dev.apoc.mobs.entity.InfectedTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class BulwarkGameTests {
    private BulwarkGameTests() {}

    private static Bulwark guard(GameTestHelper h) {
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(8.5, 0, 6.5));
        mob.setNoAi(true);
        mob.setYRot(0);
        mob.setAggressive(true);
        return mob;
    }

    private static IronGolem golem(GameTestHelper h, double x, double z) {
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, new Vec3(x, 0, z));
        prey.setNoAi(true);
        return prey;
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void onlyTheFrontIsArmoured(GameTestHelper h) {
        Bulwark mob = guard(h);
        IronGolem attacker = golem(h, 8.5, 10.5);
        mob.hurt(mob.damageSources().mobAttack(attacker), 20);
        h.assertTrue(mob.getHealth() == 295, "the plates did not stop three quarters");
        attacker.moveTo(mob.position().add(0, 0, -4));
        mob.invulnerableTime = 0;
        mob.hurt(mob.damageSources().mobAttack(attacker), 20);
        h.assertTrue(mob.getHealth() == 275, "the plates protected its back");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void thePlatesCoverBothKneesToTheBottomOfTheStride(GameTestHelper h) {
        Bulwark mob = guard(h);
        h.startSequence().thenExecuteAfter(2, () -> {
            var plate = mob.getParts()[Place.WALL.ordinal()].getBoundingBox();
            for (Place side : new Place[] {Place.LEFT, Place.RIGHT}) {
                var knee = mob.getParts()[side.ordinal()].getBoundingBox();
                for (double x : new double[] {knee.minX, knee.maxX}) {
                    Vec3 low = new Vec3(x, mob.getY() + 0.8, knee.maxZ);
                    h.assertTrue(plate.clip(low.add(0, 0, 3), low).isPresent(), "the plate left " + side + " exposed");
                }
            }
        }).thenSucceed();
    }

    private static void shoot(GameTestHelper h, Bulwark mob, boolean front) {
        Arrow arrow = new Arrow(EntityType.ARROW, mob.level());
        arrow.setPos(mob.position().add(front ? 0.33 : 2, 1.23, front ? 2.8 : 0.12));
        arrow.setNoGravity(true);
        arrow.setBaseDamage(10);
        arrow.setDeltaMovement(front ? new Vec3(0, 0, -2) : new Vec3(-2, 0, 0));
        mob.invulnerableTime = 0;
        if (front) {
            var hit = ProjectileUtil.getEntityHitResult(mob.level(), arrow, arrow.position(), arrow.position().add(arrow.getDeltaMovement()),
                    mob.getBoundingBox().inflate(2), e -> e.isPickable());
            h.assertTrue(hit != null && hit.getEntity() == mob.getParts()[Place.WALL.ordinal()], "the arrow missed the plate");
        }
        mob.level().addFreshEntity(arrow);
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void anArrowMustGetPastThePlates(GameTestHelper h) {
        Bulwark mob = guard(h);
        h.startSequence().thenExecuteAfter(2, () -> shoot(h, mob, true))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(mob.getHealth() == 295, "no quarter hit");
                    shoot(h, mob, false);
                }).thenExecuteAfter(3, () -> {
                    h.assertTrue(!mob.broken(true) && mob.getHealth() == 275, "the first arrow reached the knee");
                    shoot(h, mob, false);
                }).thenExecuteAfter(3, () -> {
                    h.assertTrue(mob.broken(true) && mob.getHealth() == 255, "forty did not break the knee");
                }).thenSucceed();
    }

    /** TaCZ clears the hurt cooldown between the ordinary and armour-piercing portions of a round. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void bothPartsOfOneRoundHitTheSameKnee(GameTestHelper h) {
        Bulwark mob = guard(h);
        var source = hit(mob, Place.LEFT, 14, 26);
        h.assertTrue(mob.broken(true) && mob.getHealth() == 260, "lost part of the round");
        mob.invulnerableTime = 0;
        mob.getParts()[Place.RIGHT.ordinal()].hurt(source, 40);
        h.assertTrue(!mob.broken(false) && mob.getHealth() == 260, "one round hit both knees");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void oneRoundCannotHitTheBodyBehindThePlate(GameTestHelper h) {
        Bulwark mob = guard(h);
        Arrow shot = new Arrow(EntityType.ARROW, mob.level());
        shot.setPos(mob.position().add(0, 1.25, 2));
        shot.setDeltaMovement(0, 0, -2);
        var source = mob.damageSources().arrow(shot, null);
        var plate = mob.getParts()[Place.WALL.ordinal()];
        plate.hurt(source, 12);
        mob.invulnerableTime = 0;
        plate.hurt(source, 28);
        mob.invulnerableTime = 0;
        mob.hurt(source, 40);
        h.assertTrue(mob.getHealth() == 290, "lost part of the hit or hit again behind the wall");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void theRestOfARoundStillHurtsAfterItBreaksTheKnee(GameTestHelper h) {
        Bulwark mob = guard(h);
        hit(mob, Place.LEFT, 35);
        hit(mob, Place.LEFT, 5, 15);
        h.assertTrue(mob.broken(true) && mob.getHealth() == 245, "the broken knee swallowed the rest of the hit");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void aRoundTracedThroughTheBodyKeepsItsHeadHit(GameTestHelper h) {
        Bulwark mob = guard(h);
        mob.setAggressive(false);
        h.startSequence().thenExecuteAfter(2, () -> {
            Arrow shot = new Arrow(EntityType.ARROW, mob.level());
            shot.setPos(mob.getParts()[Place.HEAD.ordinal()].position().add(2, 0, 0));
            shot.setDeltaMovement(-2, 0, 0);
            var source = mob.damageSources().arrow(shot, null);
            mob.hurt(source, 7);
            shot.setDeltaMovement(Vec3.ZERO);
            mob.invulnerableTime = 0;
            mob.hurt(source, 13);
            h.assertTrue(mob.getHealth() == 260, "both portions should have hit the core");
        }).thenSucceed();
    }

    private static DamageSource hit(Bulwark mob, Place place, int... portions) {
        Arrow shot = new Arrow(EntityType.ARROW, mob.level());
        shot.setPos(mob.position().add(2, 1.25, 0));
        var source = mob.damageSources().arrow(shot, null);
        for (int damage : portions) {
            mob.invulnerableTime = 0;
            mob.getParts()[place.ordinal()].hurt(source, damage);
        }
        return source;
    }

    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 130)
    public static void aKneeExposesTheCoreForFiveSeconds(GameTestHelper h) {
        Bulwark mob = guard(h);
        hit(mob, Place.LEFT, 40);
        h.startSequence().thenExecuteAfter(99, () -> {
            h.assertTrue(mob.kneeling() && !mob.guarding(), "it got up early");
            hit(mob, Place.HEAD, 10);
            h.assertTrue(mob.getHealth() == 240, "the core was covered");
        }).thenExecuteAfter(1, () -> {
            h.assertTrue(!mob.kneeling() && mob.guarding(), "still down");
            h.assertTrue(mob.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.16, "not limping");
        }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 130)
    public static void itStandsAtFullHeightAfterMissingTheHundredthTick(GameTestHelper h) {
        Bulwark mob = InfectedTypes.BULWARK.get().create(h.getLevel());
        mob.setPersistenceRequired();
        mob.moveTo(h.absoluteVec(new Vec3(8.5, 0, 6.5)));
        mob.setNoAi(true);
        hit(mob, Place.LEFT, 40);
        h.assertTrue(mob.getBbHeight() == 3.2F, "not down");
        // Keep the same entity out of the tick list until its kneeling time has passed.
        h.startSequence().thenExecuteAfter(102, () -> h.getLevel().addFreshEntity(mob))
                .thenExecuteAfter(2, () -> h.assertTrue(mob.getBbHeight() == 4.2F && mob.getEyeHeight() == 3.65F, "still knee high"))
                .thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void itLosesPreyInAnotherDimension(GameTestHelper h) {
        Bulwark mob = guard(h);
        IronGolem prey = EntityType.IRON_GOLEM.create(h.getLevel().getServer().getLevel(Level.NETHER));
        prey.moveTo(mob.position().add(0, 0, 7));
        mob.setTarget(prey);
        mob.setNoAi(false);
        h.startSequence().thenExecuteAfter(2, () -> h.assertTrue(mob.getTarget() != prey && mob.getNavigation().isDone(),
                "still after prey in another dimension")).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void onItsArmsItCanStillStrike(GameTestHelper h) {
        Bulwark mob = guard(h);
        hit(mob, Place.LEFT, 40);
        hit(mob, Place.RIGHT, 40);
        h.assertTrue(mob.crawling() && !mob.guarding() && mob.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.1, "not crawling");
        IronGolem prey = golem(h, 8.5, 9.5);
        mob.setTarget(prey);
        mob.setNoAi(false);
        h.succeedWhen(() -> h.assertTrue(prey.getHealth() == 86 && !mob.guarding(), "no crawling blow"));
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void itSweepsOnlyEnemiesInFront(GameTestHelper h) {
        Bulwark mob = guard(h);
        IronGolem prey = golem(h, 8.5, 10.5), edge = golem(h, 11.5, 8.5), side = golem(h, 5.5, 7.5);
        var infected = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(6.5, 0, 9.5));
        infected.setNoAi(true);
        mob.setTarget(prey);
        mob.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(mob.blowAge(0) == 0, "not winding up"))
                .thenExecuteAfter(23, () -> h.assertTrue(!mob.guarding() && prey.getHealth() == 100, "too early"))
                .thenExecuteAfter(1, () -> {
                    h.assertTrue(prey.getHealth() == 86 && edge.getHealth() == 86, "missed inside the arc");
                    h.assertTrue(side.getHealth() == 100 && infected.getHealth() == infected.getMaxHealth(), "hit friend or bystander");
                }).thenExecuteAfter(20, () -> h.assertTrue(mob.guarding(), "did not close the wall")).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, skyAccess = true)
    public static void itSweepsDownhill(GameTestHelper h) {
        Bulwark mob = guard(h);
        mob.setPos(mob.position().add(0, 2, 0));
        var prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 9.5));
        new BulwarkBlow().sweep(mob, h.getLevel());
        h.assertTrue(prey.getHealth() == 6, "missed someone two blocks below");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-wall", skyAccess = true)
    public static void theSlabsUnderfootAreNotAWall(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Bulwark mob = guard(h);
        mob.setPos(mob.position().add(0, 0.5, 0));
        BlockPos road = new BlockPos(8, 0, 8);
        BulwarkBlow blow = new BulwarkBlow();
        h.setBlock(road, Blocks.STONE_SLAB);
        h.assertFalse(blow.blocked(mob), "would break the road");
        h.setBlock(road, Blocks.STONE);
        h.assertFalse(blow.blocked(mob), "would break what it can step over");
        h.setBlock(road.above(2), Blocks.STONE);
        h.assertTrue(blow.blocked(mob), "ignored what is before its breast");
        h.succeed();
    }

    /** In the corner of two walls, with the one it is after beyond the corner: it takes both. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-corner", timeoutTicks = 500)
    public static void noCornerHoldsIt(GameTestHelper h) {
        TestPlayers.onlooker(h);
        for (int i = 0; i <= 6; i++) for (int y = 0; y < 3; y++) {
            h.setBlock(new BlockPos(i, y, 6), Blocks.STONE_BRICKS);
            h.setBlock(new BlockPos(6, y, i), Blocks.STONE_BRICKS);
        }
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(4.5, 0, 4.5));
        mob.setTarget(golem(h, 14.5, 14.5));
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(mob.position()).x > 7 && h.relativeVec(mob.position()).z > 7, "it stands in the corner"));
    }

    /** The way there bends: it faces the bend, not the one it is after beyond the houses. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-bend", skyAccess = true)
    public static void itLooksWhereItGoes(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(2.5, 0, 2.5));
        IronGolem prey = golem(h, 15.5, 15.5);
        h.onEachTick(() -> {
            if (h.getTick() < 40) mob.follow(prey, h.absoluteVec(new Vec3(2.5, 0, 15.5)));
        });
        h.runAfterDelay(40, () -> h.assertTrue(Math.abs(Mth.wrapDegrees(mob.getYRot())) < 15 && h.relativeVec(mob.position()).z > 3.5, "it faces " + mob.getYRot()));
        // The horde is over, and nobody shows it the way any more.
        h.runAfterDelay(80, () -> {
            h.assertTrue(Mth.wrapDegrees(mob.getYRot()) < -25, "it still goes the old way, facing " + mob.getYRot());
            h.succeed();
        });
    }

    /** Cobwebs from side to side: it goes through them at its pace. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-webs", skyAccess = true, timeoutTicks = 260)
    public static void noWebHoldsIt(GameTestHelper h) {
        TestPlayers.onlooker(h);
        for (int x = 1; x < 16; x++) for (int z = 5; z < 10; z++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.COBWEB);
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(8.5, 0, 3.5));
        mob.setTarget(golem(h, 8.5, 14.5));
        h.assertFalse(mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40)), "wire slows it");
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(mob.position()).z > 9.5, "it hangs in the webs"));
    }

    /** What held it for ten seconds is gone: it walks on at its pace. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-freed", skyAccess = true, timeoutTicks = 300)
    public static void setFreeItWalksOn(GameTestHelper h) {
        TestPlayers.onlooker(h);
        for (int x = 0; x <= 16; x++) for (int y = 0; y < 6; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.BEDROCK);
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(8.5, 0, 3.5));
        mob.setTarget(golem(h, 8.5, 15.5));
        h.runAfterDelay(200, () -> {
            h.assertTrue(h.relativeVec(mob.position()).z < 6, "bedrock did not hold it");
            for (int x = 0; x <= 16; x++) for (int y = 0; y < 6; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.AIR);
        });
        h.runAfterDelay(270, () -> {
            h.assertTrue(h.relativeVec(mob.position()).z > 7.5, "it crept to " + h.relativeVec(mob.position()));
            h.succeed();
        });
    }

    /** Planks across a passage it just fits into: no room to step onto them, so it strikes them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-low", timeoutTicks = 500)
    public static void itStrikesWhatItHasNoRoomToStepOver(GameTestHelper h) {
        TestPlayers.onlooker(h);
        for (int x = 0; x <= 16; x++) {
            for (int z = 4; z < 11; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 0, 7), Blocks.OAK_PLANKS);
        }
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(8.5, 0, 3.5));
        mob.setTarget(golem(h, 8.5, 15.5));
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(mob.position()).z > 8.5, "it stands before the planks"));
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-wall")
    public static void whatItsBodyPassesStaysWhole(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Bulwark mob = guard(h);
        mob.setPos(h.absoluteVec(new Vec3(8.3, 0, 6.5)));
        BlockPos wall = new BlockPos(8, 1, 8), pane = new BlockPos(9, 1, 8);
        h.setBlock(wall, Blocks.OAK_PLANKS);
        h.setBlock(pane, Blocks.IRON_BARS);
        h.setBlock(pane, Blocks.GLASS_PANE);
        BulwarkBlow blow = new BulwarkBlow();
        for (int i = 0; i < 4; i++) blow.sweep(mob, h.getLevel());
        h.assertBlockPresent(Blocks.AIR, wall);
        h.assertBlockPresent(Blocks.GLASS_PANE, pane);
        h.succeed();
    }

    /** A row of planks across its way, a block high: it goes over them and leaves them be. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-over", skyAccess = true, timeoutTicks = 400)
    public static void itStepsOverWhatIsLow(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        for (int x = 1; x < 16; x++) h.setBlock(new BlockPos(x, 0, 7), Blocks.OAK_PLANKS);
        Bulwark mob = h.spawn(InfectedTypes.BULWARK.get(), new Vec3(8.5, 0, 3.5));
        IronGolem prey = golem(h, 8.5, 14.5);
        mob.setTarget(prey);
        h.succeedWhen(() -> {
            h.assertTrue(h.relativeVec(mob.position()).z > 9, "it is still on this side");
            for (int x = 1; x < 16; x++) h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(x, 0, 7));
        });
    }

    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 85)
    public static void itFallsBeforeItTurnsToAsh(GameTestHelper h) {
        Bulwark mob = guard(h);
        h.assertTrue(mob.getType().is(ApocTags.Entities.BOSS) && mob.getType().is(ApocTags.Entities.INFECTED)
                && mob.getType().is(ApocTags.Entities.LEAVES_CORPSE), "wrong tags");
        mob.kill();
        h.startSequence().thenExecuteAfter(24, () -> h.assertTrue(!mob.isRemoved() && !Ash.dissolving(mob), "gone before it fell"))
                .thenExecuteAfter(12, () -> h.assertTrue(Ash.dissolving(mob), "no ash"))
                .thenExecuteAfter(26, () -> h.assertTrue(mob.isRemoved(), "still there after three seconds")).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "bulwark-wall", timeoutTicks = 600)
    public static void itBreaksThroughTheWallInItsWay(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        // From side to side: it would walk round less.
        for (int x = 0; x <= 16; x++) for (int y = 0; y < 3; y++) for (int z = 9; z < 11; z++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
        Bulwark mob = guard(h);
        mob.setTarget(golem(h, 8.5, 15.5));
        mob.setNoAi(false);
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(mob.position()).z > 10.3, "the wall still holds it"));
    }
}
