package dev.apoc.guns.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.throwable.Grenades;
import dev.apoc.guns.throwable.ThrownGrenade;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Hand grenades (design doc, mobs: the first block of the creature AI, "七"): the burst, the flash, the fuse, the throw. */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class GrenadeGameTests {
    private static final String EMPTY = "gametest/empty";

    private GrenadeGameTests() {}

    private static Husk husk(GameTestHelper h, Vec3 at) {
        Husk husk = h.spawn(EntityType.HUSK, at);
        husk.setNoAi(true);
        return husk;
    }

    private static ThrownGrenade grenade(GameTestHelper h, Item kind, Vec3 at, int fuse) {
        Vec3 where = h.absoluteVec(at);
        ThrownGrenade g = new ThrownGrenade(h.getLevel(), where.x, where.y, where.z, new ItemStack(kind));
        g.setDeltaMovement(Vec3.ZERO);
        g.setFuse(fuse);
        h.getLevel().addFreshEntity(g);
        return g;
    }

    /** The burst hurts the most at the middle, less further off, none past four blocks or behind a wall; it breaks nothing. */
    @GameTest(template = EMPTY, batch = "grenade-frag", timeoutTicks = 100)
    public static void theBurst(GameTestHelper h) {
        Husk near = husk(h, new Vec3(2.5, 0, 1.5)), far = husk(h, new Vec3(4.5, 0, 1.5)), beyond = husk(h, new Vec3(6.5, 0, 1.5)),
                walled = husk(h, new Vec3(-1.5, 0, 1.5));
        for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) h.setBlock(new BlockPos(0, y, z), Blocks.STONE);
        h.setBlock(new BlockPos(1, 0, 3), Blocks.GLASS);
        grenade(h, Grenades.FRAG.get(), new Vec3(1.5, 0, 1.5), 1);
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    float nearLost = near.getMaxHealth() - near.getHealth(), farLost = far.getMaxHealth() - far.getHealth();
                    h.assertTrue(Math.abs(nearLost - 15) < 1.2F, "a block off it took " + nearLost + ", not about 15");
                    h.assertTrue(Math.abs(farLost - 5) < 1.2F, "three blocks off it took " + farLost + ", not about 5");
                    h.assertTrue(beyond.getHealth() == beyond.getMaxHealth(), "five blocks off it took " + (beyond.getMaxHealth() - beyond.getHealth()));
                    h.assertTrue(walled.getHealth() == walled.getMaxHealth(), "behind a wall it took " + (walled.getMaxHealth() - walled.getHealth()));
                    h.assertTrue(near.getLastDamageSource() != null && near.getLastDamageSource().is(Grenades.FRAG_DAMAGE_TYPE), "hurt by " + near.getLastDamageSource());
                    h.assertBlockPresent(Blocks.GLASS, new BlockPos(1, 0, 3));
                    h.assertBlockPresent(Blocks.STONE, new BlockPos(0, 1, 1));
                })
                .thenSucceed();
    }

    /** Dropped, it bounces, comes to lie still on the ground and goes off on its fuse, not before. */
    @GameTest(template = EMPTY, batch = "grenade-fuse", timeoutTicks = 200)
    public static void theFuse(GameTestHelper h) {
        ThrownGrenade g = grenade(h, Grenades.FLASHBANG.get(), new Vec3(1.5, 3, 1.5), Grenades.Kind.FLASH.fuse);
        g.setDeltaMovement(0.1, 0, 0);
        h.assertTrue(g.fuse() == 30 && g.kind() == Grenades.Kind.FLASH, "a flashbang with a fuse of " + g.fuse());
        double floor = h.absoluteVec(Vec3.ZERO).y;
        h.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(!g.isRemoved() && g.getDeltaMovement().lengthSqr() < 1e-6 && Math.abs(g.getY() - floor) < 0.2,
                            "it does not lie still on the ground: at " + (g.getY() - floor) + " moving " + g.getDeltaMovement());
                })
                .thenIdle(10)
                .thenExecute(() -> h.assertTrue(g.isRemoved(), "it did not go off"))
                .thenSucceed();
    }

    /** The flash blinds the creatures that see it within twelve blocks, not those behind a wall or further; players by how they face it. */
    @GameTest(template = EMPTY, batch = "grenade-flash", timeoutTicks = 100)
    public static void theFlash(GameTestHelper h) {
        Husk seeing = husk(h, new Vec3(4.5, 0, 1.5)), walled = husk(h, new Vec3(-1.5, 0, 1.5)), far = husk(h, new Vec3(15.5, 0, 1.5));
        for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) h.setBlock(new BlockPos(0, y, z), Blocks.STONE);
        ThrownGrenade g = grenade(h, Grenades.FLASHBANG.get(), new Vec3(1.5, 0, 1.5), 1);
        Vec3 at = g.position().add(0, 0.2, 0);
        FakePlayer viewer = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "viewer"));
        Vec3 stand = h.absoluteVec(new Vec3(1.5, 0, 6.5));
        viewer.moveTo(stand.x, stand.y, stand.z, 180, 0); // facing north, at it
        float facing = ThrownGrenade.dazzled(viewer, at);
        viewer.setYRot(90); // to the side
        float side = ThrownGrenade.dazzled(viewer, at);
        viewer.setYRot(0); // away
        float away = ThrownGrenade.dazzled(viewer, at);
        h.assertTrue(facing == 5 && side == 2.5F && away == 1, "dazzled facing " + facing + ", to the side " + side + ", away " + away);
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    h.assertTrue(seeing.hasEffect(MobEffects.BLINDNESS), "the one that saw it is not blinded");
                    h.assertTrue(!walled.hasEffect(MobEffects.BLINDNESS) && !far.hasEffect(MobEffects.BLINDNESS), "one behind a wall or far off is blinded");
                    h.assertTrue(seeing.getHealth() == seeing.getMaxHealth(), "the flash hurt");
                })
                .thenSucceed();
    }

    /** A player throws one where they look, and has one fewer; anyone else throws it as vanilla throws what it can. */
    @GameTest(template = EMPTY, batch = "grenade-throw")
    public static void theThrow(GameTestHelper h) {
        FakePlayer thrower = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "thrower"));
        Vec3 stand = h.absoluteVec(new Vec3(1.5, 0, 1.5));
        thrower.moveTo(stand.x, stand.y, stand.z, 0, -20);
        thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Grenades.FRAG.get(), 2));
        thrower.getMainHandItem().use(h.getLevel(), thrower, InteractionHand.MAIN_HAND);
        h.assertTrue(thrower.getMainHandItem().getCount() == 1 && thrower.getCooldowns().isOnCooldown(Grenades.FRAG.get()), "it was not used up, or can be thrown again at once");
        var thrown = h.getLevel().getEntitiesOfClass(ThrownGrenade.class, thrower.getBoundingBox().inflate(3));
        h.assertTrue(thrown.size() == 1 && thrown.getFirst().thrower() == thrower && thrown.getFirst().getDeltaMovement().z > 0.5,
                "thrown: " + thrown);
        thrown.forEach(ThrownGrenade::discard);
        Projectile dispensed = ((ProjectileItem) Grenades.FLASHBANG.get()).asProjectile(h.getLevel(), stand, new ItemStack(Grenades.FLASHBANG.get()), Direction.NORTH);
        h.assertTrue(dispensed instanceof ThrownGrenade t && t.kind() == Grenades.Kind.FLASH && t.fuse() == 30, "dispensed " + dispensed);
        h.assertTrue(new ItemStack(Grenades.FRAG.get()).is(TagKey.create(Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("apoc_mobs", "grenades")))
                && new ItemStack(Grenades.FLASHBANG.get()).is(TagKey.create(Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("apoc_mobs", "flashbangs"))),
                "bandits would not know them for grenades");
        h.succeed();
    }
}
