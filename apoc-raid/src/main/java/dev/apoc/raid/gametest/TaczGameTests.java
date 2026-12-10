package dev.apoc.raid.gametest;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With Timeless and Classics Zero installed ({@link GunModTests}): a real gun fired. */
@PrefixGameTestTemplate(false)
public final class TaczGameTests {
    private TaczGameTests() {}

    /** A glock fired is heard, as loud as a gunshot; silenced, as a silenced one; a monster's not at all. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = TestWaits.TIMEOUT)
    public static void aTaczGunIsHeard(GameTestHelper h) {
        Husk gunner = GunModTests.gunner(h);
        Husk monster = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 1, 2));
        ItemStack gun = glock();
        ItemStack silencer = AttachmentItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "muzzle_silencer_ptilopsis")).build();
        IGun type = IGun.getIGunOrNull(gun);
        h.assertTrue(type != null && type.allowAttachment(gun, silencer), "the test's silencer does not go on the test's gun");
        draw(gunner, gun);
        draw(monster, glock());
        // TaCZ's delays are in real time, and the GameTest server's ticks are not: each shot is tried until it goes off.
        h.startSequence()
                .thenWaitUntil(TestWaits.resting(() -> fire(h, gunner)))
                .thenWaitUntil(TestWaits.resting(() -> fire(h, monster)))
                .thenExecute(() -> {
                    h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot())), "fired, heard " + GunModTests.heard(gunner));
                    h.assertTrue(GunModTests.heard(monster).isEmpty(), "a monster's gun was heard: " + GunModTests.heard(monster));
                    type.installAttachment(h.getLevel().registryAccess(), gun, silencer);
                    draw(gunner, gun);
                })
                .thenIdle(30)
                .thenWaitUntil(TestWaits.resting(() -> fire(h, gunner)))
                .thenExecute(() -> h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot(),
                        (float) RaidConfig.noise().silencedGunshot())), "silenced, heard " + GunModTests.heard(gunner)))
                .thenSucceed();
    }

    private static ItemStack glock() {
        return GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "glock_17")).setAmmoCount(10).setAmmoInBarrel(true)
                .setFireMode(FireMode.SEMI).build();
    }

    private static void draw(Husk gunner, ItemStack gun) {
        gunner.setItemInHand(InteractionHand.MAIN_HAND, gun);
        IGunOperator operator = IGunOperator.fromLivingEntity(gunner);
        operator.initialData();
        operator.draw(gunner::getMainHandItem);
    }

    private static void fire(GameTestHelper h, Husk gunner) {
        ShootResult result = IGunOperator.fromLivingEntity(gunner).shoot(() -> -90f, () -> 0f); // straight up
        h.assertTrue(result == ShootResult.SUCCESS, "the gun did not fire: " + result);
    }
}
