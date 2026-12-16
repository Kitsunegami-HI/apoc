package dev.apoc.raid.gametest;

import com.atsuishio.superbwarfare.api.event.ShootEvent;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With Superb Warfare installed ({@link GunModTests}): a real gun fired. */
@PrefixGameTestTemplate(false)
public final class SuperbWarfareGameTests {
    private SuperbWarfareGameTests() {}

    /**
     * A glock fired twice in a row is heard once, as loud as a gunshot; silenced, as a silenced one; a monster's, and a taser,
     * not at all. Its shots are not asked how loud their round was ({@code Gunshots.shot}): without apoc-guns, the stand-in
     * for it says half of its gunner's, and they are heard whole all the same.
     */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = 400)
    public static void aSuperbWarfareGunIsHeard(GameTestHelper h) {
        Husk gunner = GunModTests.gunner(h);
        Husk monster = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 1, 2));
        StandInLoudness.set(gunner, 0.5);
        h.startSequence()
                .thenExecute(() -> NeoForge.EVENT_BUS.post(new ShootEvent.Post(new ShootParameters(gunner, gunner, h.getLevel(), gunner.position(),
                        gunner.getLookAngle(), GunData.from(gun("taser")), 0, false, null, null)))) // it wants charging to fire
                .thenExecute(() -> fire(h, monster, "glock_17", false))
                .thenExecute(() -> fire(h, gunner, "glock_17", false))
                .thenIdle(8)
                .thenExecute(() -> fire(h, gunner, "glock_17", false))
                .thenExecute(() -> {
                    h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot())), "twice fired, heard " + GunModTests.heard(gunner));
                    h.assertTrue(GunModTests.heard(monster).isEmpty(), "a monster's gun was heard: " + GunModTests.heard(monster));
                })
                .thenIdle(30)
                .thenExecute(() -> fire(h, gunner, "glock_17", true))
                .thenExecute(() -> {
                    StandInLoudness.clear(gunner);
                    h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot(), (float) RaidConfig.noise().silencedGunshot())),
                            "silenced, heard " + GunModTests.heard(gunner));
                })
                .thenSucceed();
    }

    private static ItemStack gun(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("superbwarfare", id)));
    }

    private static void fire(GameTestHelper h, Husk gunner, String gun, boolean silenced) {
        ItemStack stack = gun(gun);
        gunner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        GunData data = GunData.from(stack);
        if (silenced) data.attachment.set(AttachmentType.BARREL, 2);
        data.ammo.set(10);
        h.assertTrue(data.canShoot(gunner), "the " + gun + " cannot be fired");
        data.shoot(gunner, 0, false, null);
    }
}
