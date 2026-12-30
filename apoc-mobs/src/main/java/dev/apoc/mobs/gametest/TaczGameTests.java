package dev.apoc.mobs.gametest;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.init.ModDamageTypes;
import com.tacz.guns.util.time.GunTime;
import dev.apoc.mobs.bandit.BanditArms;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Gunner;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
        Infected other = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 4.5));
        EntityKineticBullet bullet = new EntityKineticBullet(EntityKineticBullet.TYPE, h.getLevel());
        bullet.setOwner(t);
        h.assertFalse(other.hurt(ModDamageTypes.Sources.bullet(h.getLevel().registryAccess(), bullet, t, false), 8), "it shot its own side");
        h.assertTrue(other.getLastHurtByMob() == null, "the shot angered it");
        h.succeed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/arena", timeoutTicks = 300)
    public static void theRifleFiresInShortBursts(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), new Vec3(8.5, 0, 14.5));
        t.draw(0, true);
        ItemStack rifle = BanditArms.LOADER.entries().values().stream().filter(a -> a.tier().equals(Gunner.ID))
                .flatMap(a -> a.weapons().stream()).map(BanditArms.Arm::item)
                .filter(i -> IGun.getIGunOrNull(i).getGunId(i).getPath().equals("ak47")).findFirst().orElseThrow().copy();
        t.setItemSlot(EquipmentSlot.MAINHAND, rifle);
        Firearm gun = Firearms.of(rifle);
        gun.load(t, 6);
        h.assertTrue(gun.automatic(t) && rounds(rifle) == 6, "the rifle is not ready with six rounds");
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, new Vec3(8.5, 0, 1.5));
        prey.setNoAi(true);
        prey.setInvulnerable(true);
        t.setTarget(prey);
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

    private static int rounds(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
    }
}
