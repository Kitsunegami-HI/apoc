package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.FallenPart;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.TendrilPart;
import dev.apoc.mobs.entity.TendrilPose;
import dev.apoc.mobs.entity.WreckMimic;
import java.util.Arrays;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class TendrilGameTests {
    private static final Vec3 MIDDLE = new Vec3(8.5, 0, 8.5);

    private TendrilGameTests() {}

    private static WreckMimic opened(GameTestHelper h) {
        WreckMimic car = h.spawn(InfectedTypes.WRECK_MIMIC.get(), MIDDLE);
        car.setNoAi(true);
        car.setYRot(180);
        h.assertFalse(car.isMultipartEntity(), "the parked car has exposed limbs");
        car.hurt(h.getLevel().damageSources().generic(), 1);
        return car;
    }

    private static TendrilPart part(WreckMimic car, int index) {
        return Arrays.stream(car.getParts()).filter(p -> p.index() == index).findFirst().orElseThrow();
    }

    private static DamageSource round(GameTestHelper h, float weight) {
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        TestSevering.worth(arrow, weight);
        return h.getLevel().damageSources().arrow(arrow, null);
    }

    private static void burst(GameTestHelper h, WreckMimic car, int index) {
        car.invulnerableTime = 0;
        part(car, index).hurt(round(h, 4), 5);
        h.assertTrue(car.shattered(index), "did not burst " + index);
    }

    private static List<FallenPart> fallen(WreckMimic car) {
        return car.level().getEntitiesOfClass(FallenPart.class, car.getBoundingBox().inflate(4),
                e -> e.of() == InfectedTypes.WRECK_MIMIC.get());
    }

    /** Aim down from above. Strike the very part the player would pick, not a manufactured hit on the parent. */
    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-axe")
    public static void cuttingOneLashDropsItAndWeakensTheNextBlow(GameTestHelper h) {
        WreckMimic car = opened(h);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(11.5, 0, 8.5));
        h.runAtTickTime(20, () -> {
            try {
                Vec3 at = car.tendrilCentre(12), above = at.add(0, 2, 0);
                var hit = ProjectileUtil.getEntityHitResult(p, above, at, new AABB(above, at).inflate(1), Entity::isPickable, 100);
                h.assertTrue(hit != null && hit.getEntity() instanceof TendrilPart, "could not aim at a lash");
                TendrilPart limb = (TendrilPart) hit.getEntity();
                h.assertTrue(limb.index() == 12, "picked " + limb.index());
                TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
                TestPlayers.charge(p, true);
                TestPlayers.aim(p, limb.position());
                p.attack(limb);
                h.assertTrue(car.gone(12) && !car.shattered(12) && !limb.isPickable(), "the axe did not sever the lash");
                h.assertTrue(car.supports() == 8 && car.lashes() == 5, "lost more than one");
                h.assertTrue(car.getAttributeValue(Attributes.ATTACK_DAMAGE) == 5, "attack damage did not fall");
                h.assertTrue(Math.abs(car.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.29) < 1e-5, "slowed down too");
            } finally {
                TestPlayers.leave(p);
            }
        });
        h.runAtTickTime(23, () -> {
            h.assertTrue(fallen(car).size() == 1, "expected one fallen lash");
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void aRoundHitsOnlyOneSupportAndNoShellTwice(GameTestHelper h) {
        WreckMimic car = opened(h);
        h.runAtTickTime(20, () -> {
            DamageSource shot = round(h, 4);
            float before = car.getHealth();
            part(car, 2).hurt(shot, 5);
            car.invulnerableTime = 0;
            h.assertFalse(part(car, 3).hurt(shot, 5) || car.hurt(shot, 5), "one round hit another place");
            h.assertTrue(car.getHealth() == before - 1.25F && car.shattered(2), "wrong body share or missing burst");
            h.assertTrue(car.supports() == 7 && car.lashes() == 6, "wrong bank");
            h.assertTrue(Math.abs(car.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.29 * 7 / 8) < 1e-5, "wrong speed");
            DamageSource blast = h.getLevel().damageSources().explosion(shot.getDirectEntity(), null);
            h.assertFalse(part(car, 0).hurt(blast, 5), "explosion struck a limb");
            h.assertTrue(car.hurt(blast, 5) && car.getHealth() == before - 6.25F, "explosion missed shell");
        });
        h.runAtTickTime(23, () -> {
            h.assertTrue(fallen(car).isEmpty(), "a shattered limb left a piece");
            car.discard();
            h.assertTrue(h.getLevel().getEntities((Entity) null, car.getBoundingBox().inflate(5),
                    e -> e instanceof TendrilPart part && part.getParent() == car).isEmpty(), "orphaned hit boxes");
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void twoSharesOfOneRoundCanBurstOneLimb(GameTestHelper h) {
        WreckMimic car = opened(h);
        h.runAtTickTime(18, () -> {
            DamageSource shot = round(h, 2);
            TendrilPart lash = part(car, 10);
            lash.hurt(shot, 5);
            h.assertFalse(car.gone(10), "half a round burst the lash");
            car.invulnerableTime = 0;
            lash.hurt(shot, 5);
            h.assertTrue(car.shattered(10) && car.lashes() == 5, "the two shares did not add up");
            car.invulnerableTime = 0;
            h.assertFalse(lash.hurt(round(h, 4), 5), "a new shot hit a vanished lash");
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-grounded")
    public static void noSupportsPinsItButItStillStrikes(GameTestHelper h) {
        WreckMimic car = opened(h);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Vec3[] start = new Vec3[1];
        h.runAtTickTime(18, () -> {
            for (int i = 0; i < TendrilPose.SUPPORTS; i++) burst(h, car, i);
            h.assertTrue(car.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0 && car.lashes() == 6, "not grounded");
            // Measure its own travel, not the knockback of eight rounds.
            car.setDeltaMovement(Vec3.ZERO);
            start[0] = car.position();
            car.setNoAi(false);
            car.setTarget(p);
        });
        h.runAtTickTime(42, () -> {
            h.assertTrue(car.position().distanceTo(start[0]) < 0.1, "chased without supports: " + car.position().subtract(start[0]));
            p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 6)), 0, 0);
        });
        h.succeedWhen(() -> {
            h.assertTrue(p.getHealth() < p.getMaxHealth(), "did not strike from the ground");
            TestPlayers.leave(p);
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-interrupt")
    public static void losingTheLastLashCancelsTheSwing(GameTestHelper h) {
        WreckMimic car = opened(h);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 6));
        h.runAtTickTime(18, () -> {
            for (int i = 8; i < 13; i++) burst(h, car, i);
            h.assertTrue(Math.abs(car.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1) < 1e-5, "not down to one");
            car.setDeltaMovement(Vec3.ZERO);
            car.setNoAi(false);
            car.setTarget(p);
        });
        h.onEachTick(() -> {
            if (car.lashes() == 1 && car.lashAge(0) < WreckMimic.WIND_UP) burst(h, car, 13);
        });
        h.runAtTickTime(70, () -> {
            h.assertTrue(car.isAlive() && car.lashes() == 0 && car.supports() == 8, "did not disarm");
            h.assertTrue(p.getHealth() == p.getMaxHealth(), "a missing lash did damage");
            TestPlayers.leave(p);
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void woundsAndLossesSurviveReload(GameTestHelper h) {
        WreckMimic car = opened(h);
        h.runAtTickTime(18, () -> {
            burst(h, car, 0);
            car.invulnerableTime = 0;
            part(car, 9).hurt(round(h, 1), 8); // piercing takes four off the limb
            h.assertFalse(car.gone(9), "severed before empty");
            CompoundTag tag = car.saveWithoutId(new CompoundTag());
            tag.remove("UUID");
            car.discard();
            WreckMimic loaded = InfectedTypes.WRECK_MIMIC.get().create(h.getLevel());
            loaded.load(tag);
            h.getLevel().addFreshEntity(loaded);
            h.runAfterDelay(3, () -> {
                h.assertTrue(loaded.shattered(0) && !part(loaded, 0).isPickable(), "regrew after load");
                h.assertTrue(Math.abs(loaded.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.29 * 7 / 8) < 1e-5, "forgot the limp");
                loaded.invulnerableTime = 0;
                part(loaded, 9).hurt(round(h, 1), 8);
                h.assertTrue(loaded.gone(9) && !loaded.shattered(9), "forgot partial damage");
                h.succeed();
            });
        });
    }
}
