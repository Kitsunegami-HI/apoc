package dev.apoc.mobs.gametest;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.util.TacHitResult;
import com.tacz.guns.util.time.GunTime;
import dev.apoc.mobs.bandit.BanditArms;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Gunner;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Lurer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The gunner with TaCZ's default pack. Count the chamber as well as the magazine. */
@PrefixGameTestTemplate(false)
public final class TaczGameTests {
    private TaczGameTests() {}

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/arena")
    public static void whatItCarries(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), new Vec3(8.5, 0, 8.5));
        t.draw(0, true);
        ItemStack weapon = t.getMainHandItem();
        Firearm gun = Firearms.of(weapon);
        h.assertTrue(gun != null && IGun.getIGunOrNull(weapon) != null, "no gun from the pack");
        int count = rounds(weapon);
        h.assertTrue(count >= (gun.shotgun(t) ? 2 : 6) && count <= (gun.shotgun(t) ? 5 : 14) && count <= gun.magazineRounds(t),
                "it has " + count + " rounds");
        h.succeed();
    }

    /** Enter TaCZ's hit handling itself, with a known hit point and damage. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/arena")
    public static void aStrayRoundLeavesTheHerdAlone(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), new Vec3(8.5, 0, 8.5));
        Infected other = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 4.5));
        Lurer lurer = (Lurer) h.spawn(InfectedTypes.LURER.get(), new Vec3(6.5, 0, 4.5));
        var bullet = new EntityKineticBullet(EntityKineticBullet.TYPE, h.getLevel()) {
            @Override
            public float getDamage(Vec3 at) {
                return 8;
            }

            void hit(Entity target) {
                Vec3 at = target.getBoundingBox().getCenter();
                onHitEntity(new TacHitResult(new EntityResult(target, at, false)), t.getEyePosition(), at);
            }
        };
        bullet.setOwner(t);
        other.invulnerableTime = 7;
        bullet.hit(other);
        h.assertTrue(other.invulnerableTime == 7, "the bullet cleared hurt protection");
        h.assertTrue(other.getHealth() == other.getMaxHealth() && other.getLastHurtByMob() == null, "the shot hurt or angered it");
        bullet.hit(lurer.getParts()[0]);
        h.assertTrue(lurer.lamp() != Lurer.BROKEN, "it broke the lamp");
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, new Vec3(10.5, 0, 4.5));
        bullet.hit(prey);
        h.assertTrue(prey.getHealth() < prey.getMaxHealth(), "it spared a golem too");
        bullet.setOwner(prey);
        bullet.hit(lurer.getParts()[0]);
        h.assertTrue(lurer.lamp() == Lurer.BROKEN, "it protected the lamp from other shooters");
        h.succeed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/arena", timeoutTicks = 120)
    public static void pumpsTheShotgunDuringThePause(GameTestHelper h) {
        Infected t = gunner(h, "m870", 2);
        ItemStack shotgun = t.getMainHandItem();
        long[] first = {-1};
        h.onEachTick(() -> {
            // Allow both the shot cooldown and the pump stroke to take their share of the pause.
            ShooterDataHolder data = IGunOperator.fromLivingEntity(t).getDataHolder();
            data.drawTimestamp -= 50;
            data.shootTimestamp -= 50;
            if (data.isBolting) data.boltTimestamp -= 50;
            long now = h.getLevel().getGameTime();
            if (rounds(shotgun) == 1 && first[0] < 0) first[0] = now;
            if (first[0] < 0) return;
            long gap = now - first[0];
            if (gap == 10) {
                h.assertTrue(data.isBolting || IGun.getIGunOrNull(shotgun).hasBulletInBarrel(shotgun), "still waiting to pump");
            }
            if (rounds(shotgun) == 0) {
                h.assertTrue(gap >= 15 && gap <= 30, "shots " + gap + " ticks apart");
                h.succeed();
            }
        });
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/arena", timeoutTicks = 300)
    public static void theRifleFiresInShortBursts(GameTestHelper h) {
        Infected t = gunner(h, "ak47", 6);
        ItemStack rifle = t.getMainHandItem();
        h.assertTrue(Firearms.of(rifle).automatic(t) && rounds(rifle) == 6, "the rifle is not ready with six rounds");
        List<Long> shots = new ArrayList<>();
        h.onEachTick(() -> {
            // TaCZ times the draw and the wait between rounds in real time. A test tick takes much less.
            ShooterDataHolder data = IGunOperator.fromLivingEntity(t).getDataHolder();
            data.drawTimestamp = GunTime.nowMillis() - 60000;
            data.shootTimestamp = GunTime.nowMillis() - data.baseTimestamp - 60000;
            if (rounds(rifle) < 6 - shots.size()) shots.add(h.getLevel().getGameTime());
        });
        h.succeedWhen(() -> {
            h.assertTrue(shots.size() == 6 && t.act() == 0, "shots so far " + shots);
            int first = 1;
            while (first < shots.size() && shots.get(first) - shots.get(first - 1) < 15) first++;
            h.assertTrue(first >= 2 && first <= 4 && shots.get(first) - shots.get(first - 1) <= 30, "shots at " + shots);
            h.assertTrue(rounds(rifle) == 0, "it reloaded");
        });
    }

    private static Infected gunner(GameTestHelper h, String id, int rounds) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), new Vec3(8.5, 0, 14.5));
        t.draw(0, true);
        ItemStack weapon = BanditArms.LOADER.entries().values().stream().filter(a -> a.tier().equals(Gunner.ID))
                .flatMap(a -> a.weapons().stream()).map(BanditArms.Arm::item)
                .filter(i -> IGun.getIGunOrNull(i).getGunId(i).getPath().equals(id)).findFirst().orElseThrow().copy();
        t.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        Firearms.of(weapon).load(t, rounds);
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, new Vec3(8.5, 0, 1.5));
        prey.setNoAi(true);
        prey.setInvulnerable(true);
        t.setTarget(prey);
        return t;
    }

    private static int rounds(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
    }
}
