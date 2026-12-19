package dev.apoc.raid.gametest;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * With Touhou Little Maid and TaCZ installed ({@link GunModTests}): a maid's gunshots. TLM fires a maid's TaCZ gun as
 * anyone's is fired, through TaCZ's {@link IGunOperator}, as these tests do.
 */
@PrefixGameTestTemplate(false)
public final class MaidGameTests {
    private static final ResourceLocation MAID = ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "maid");

    private MaidGameTests() {}

    /** A maid someone owns is of the players' side: her gunshot is heard, as loud as anyone's. One nobody owns is not. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = TestWaits.TIMEOUT)
    public static void anOwnedMaidsGunshotIsHeard(GameTestHelper h) {
        LivingEntity owned = maid(h, new BlockPos(1, 1, 1), UUID.randomUUID()), stray = maid(h, new BlockPos(2, 1, 2), null);
        draw(owned);
        draw(stray);
        // TaCZ's delays are in real time, and the GameTest server's ticks are not: each shot is tried until it goes off.
        h.startSequence()
                .thenWaitUntil(TestWaits.resting(() -> fire(h, owned)))
                .thenWaitUntil(TestWaits.resting(() -> fire(h, stray)))
                .thenExecute(() -> {
                    h.assertTrue(GunModTests.heard(owned).equals(List.of((float) RaidConfig.noise().gunshot())), "her gunshot was heard " + GunModTests.heard(owned));
                    h.assertTrue(GunModTests.heard(stray).isEmpty(), "a maid nobody owns was heard: " + GunModTests.heard(stray));
                })
                .thenSucceed();
    }

    /** A maid, {@code owner}'s or nobody's, who stays where she is. */
    private static TamableAnimal maid(GameTestHelper h, BlockPos at, @Nullable UUID owner) {
        TamableAnimal maid = (TamableAnimal) BuiltInRegistries.ENTITY_TYPE.get(MAID).create(h.getLevel());
        if (owner != null) {
            maid.setTame(true, false);
            maid.setOwnerUUID(owner);
        }
        maid.setNoAi(true);
        Vec3 where = Vec3.atBottomCenterOf(h.absolutePos(at));
        maid.moveTo(where.x, where.y, where.z, 0, 0);
        h.getLevel().addFreshEntity(maid);
        return maid;
    }

    /** A loaded glock in her hand, drawn. */
    private static void draw(LivingEntity maid) {
        maid.setItemInHand(InteractionHand.MAIN_HAND, GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "glock_17"))
                .setAmmoCount(10).setAmmoInBarrel(true).setFireMode(FireMode.SEMI).build());
        IGunOperator operator = IGunOperator.fromLivingEntity(maid);
        operator.initialData();
        operator.draw(maid::getMainHandItem);
    }

    private static void fire(GameTestHelper h, LivingEntity maid) {
        ShootResult result = IGunOperator.fromLivingEntity(maid).shoot(() -> -90f, () -> 0f); // straight up
        h.assertTrue(result == ShootResult.SUCCESS, "the gun did not fire: " + result);
    }
}
