package dev.apoc.gear.gametest;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * What others (bandits, dispensers) count on to throw this ordnance (design doc, mobs: the first block of the creature AI,
 * "七"): that bandits know the hand-thrown ones for grenades, and that one made the vanilla way flies as vanilla throws
 * fly, its fuse set, so where it comes down can be worked out beforehand.
 */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class ThrownByOthersGameTests {
    private static final TagKey<Item> GRENADES = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "grenades"));
    private static final List<DeferredItem<ThrowableOrdnanceItem>> THROWN = List.of(Ordnance.M67_GRENADE, Ordnance.F1_GRENADE,
            Ordnance.RGD5_GRENADE, Ordnance.RGN_GRENADE, Ordnance.VOG25_GRENADE, Ordnance.MOLOTOV, Ordnance.AN_M14_THERMITE);

    private ThrownByOthersGameTests() {}

    /** Every hand-thrown one is a grenade to bandits, and thrown the vanilla way. */
    @GameTest(template = "gametest/arena", batch = "ordnance_others")
    public static void banditsKnowThemForGrenades(GameTestHelper h) {
        for (DeferredItem<ThrowableOrdnanceItem> item : THROWN) {
            h.assertTrue(new ItemStack(item.get()).is(GRENADES), item.getId() + " is not in #apoc_mobs:grenades");
            h.assertTrue(item.get() instanceof ProjectileItem, item.getId() + " cannot be thrown the vanilla way");
        }
        h.succeed();
    }

    /** Made the vanilla way and sent off, it flies as vanilla throws do (on, then 0.99 of its speed and its gravity off) with its fuse. */
    @GameTest(template = "gametest/arena", batch = "ordnance_others", timeoutTicks = 60, skyAccess = true)
    public static void itFliesAsWorkedOut(GameTestHelper h) {
        Vec3 from = h.absoluteVec(new Vec3(3.5, 2, 8.5)), v = new Vec3(0.35, 0.4, 0);
        ItemStack stack = new ItemStack(Ordnance.M67_GRENADE.get());
        Projectile p = ((ProjectileItem) stack.getItem()).asProjectile(h.getLevel(), from, stack, Direction.UP);
        h.assertTrue(p instanceof ThrownOrdnanceEntity, "made " + p);
        ThrownOrdnanceEntity thrown = (ThrownOrdnanceEntity) p;
        thrown.setPos(from);
        thrown.setDeltaMovement(v);
        h.getLevel().addFreshEntity(thrown);
        double gravity = thrown.getGravity();
        h.assertTrue(gravity > 0, "it does not fall");
        int[] seen = {0};
        Vec3[] expected = {from};
        Vec3[] speed = {v};
        h.succeedWhen(() -> {
            // Worked out from the start to the age it has come to (it may have started late), and compared.
            for (; seen[0] < thrown.ageTicks(); seen[0]++) {
                expected[0] = expected[0].add(speed[0]);
                speed[0] = speed[0].scale(0.99).subtract(0, gravity, 0);
            }
            h.assertTrue(thrown.ageTicks() >= 8, "it has flown " + thrown.ageTicks() + " ticks");
            h.assertTrue(thrown.position().distanceTo(expected[0]) < 1e-3, "after " + thrown.ageTicks() + " ticks it is at "
                    + h.relativeVec(thrown.position()) + ", not " + h.relativeVec(expected[0]));
            h.assertTrue(!thrown.isRemoved() && OrdnanceSpec.M67.fuseTicks > thrown.ageTicks(), "it went off within " + thrown.ageTicks() + " ticks");
        });
    }

    /** Thermite lit while still in the air (a high throw) falls on burning, and burns where it comes down. */
    @GameTest(template = "gametest/arena", batch = "ordnance_others", timeoutTicks = 100, skyAccess = true)
    public static void thermiteLitInTheAirComesDown(GameTestHelper h) {
        Vec3 from = h.absoluteVec(new Vec3(8.5, 6, 8.5));
        ItemStack stack = new ItemStack(Ordnance.AN_M14_THERMITE.get());
        ThrownOrdnanceEntity thermite = (ThrownOrdnanceEntity) ((ProjectileItem) stack.getItem()).asProjectile(h.getLevel(), from, stack, Direction.UP);
        thermite.setDeltaMovement(Vec3.ZERO);
        thermite.setFuse(2);
        h.getLevel().addFreshEntity(thermite);
        double floor = h.absoluteVec(Vec3.ZERO).y;
        h.succeedWhen(() -> h.assertTrue(thermite.isBurning() && thermite.getY() - floor < 0.3,
                "burning " + thermite.isBurning() + " at " + (thermite.getY() - floor) + " above the ground"));
    }
}
