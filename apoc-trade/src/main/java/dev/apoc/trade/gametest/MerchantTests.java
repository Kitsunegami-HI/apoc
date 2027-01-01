package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Condition;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.merchant.MerchantProfile;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.trust.TrustCondition;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Merchants: placed and removed by command, standing where they were put, opening their shelves. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class MerchantTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation FARM = ApocTrade.id("farm");

    private static String at(GameTestHelper h) {
        BlockPos p = h.absolutePos(new BlockPos(1, 1, 1));
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /** Runs {@code test} once the test's chunk runs its entities, which a chunk loaded a moment ago may not yet. */
    private static void whenTicking(GameTestHelper h, Runnable test) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().isPositionEntityTicking(h.absolutePos(new BlockPos(1, 1, 1))), "not ticking"))
                .thenExecute(test);
    }

    private static Merchant placed(GameTestHelper h) {
        TestPlayers.run(h, "apoc_trade merchant place " + at(h) + " " + FARM);
        return only(h);
    }

    private static Merchant only(GameTestHelper h) {
        List<Merchant> found = h.getLevel().getEntitiesOfClass(Merchant.class, h.getBounds());
        h.assertTrue(found.size() == 1, "one merchant expected, found " + found.size());
        return found.get(0);
    }

    /** Using a merchant opens the shelf it names, for as long as the player stays near it. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void usingAMerchantOpensItsShelf(GameTestHelper h) {
        whenTicking(h, () -> {
            Merchant merchant = placed(h);
            ServerPlayer player = TestPlayers.join(h);
            try {
                player.interactOn(merchant, InteractionHand.MAIN_HAND);
                h.assertTrue(player.containerMenu instanceof ShelfMenu, "no shelf opened: " + player.containerMenu);
                ShelfMenu menu = (ShelfMenu) player.containerMenu;
                Shelf shelf = Shelf.LOADER.get(FARM).orElseThrow();
                h.assertTrue(menu.view().offers().size() == shelf.offers().size(), "not the farm's shelf: " + menu.view());
                h.assertTrue(menu.stillValid(player), "the shelf should stay open beside the merchant");
                player.moveTo(merchant.getX() + 9, merchant.getY(), merchant.getZ());
                h.assertFalse(menu.stillValid(player), "the shelf should close nine blocks away");
                player.moveTo(merchant.position());
                merchant.discard();
                h.assertFalse(menu.stillValid(player), "the shelf should close when the merchant is gone");
            } finally {
                TestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    /** Pushed, hit, offered a ride or left in mid-air, it stays; and it takes its name from the data. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void staysWhereItWasPut(GameTestHelper h) {
        whenTicking(h, () -> {
            Merchant merchant = new Merchant(Merchant.TYPE.get(), h.getLevel());
            merchant.setMerchant(FARM);
            Vec3 spot = h.absoluteVec(new Vec3(1.5, 2.5, 1.5));
            merchant.moveTo(spot);
            h.getLevel().addFreshEntity(merchant);
            ServerPlayer player = TestPlayers.join(h);
            merchant.push(1, 1, 1);
            merchant.move(MoverType.SHULKER, new Vec3(0, 1, 0));
            h.assertFalse(merchant.hurt(h.getLevel().damageSources().playerAttack(player), 100), "it was hurt");
            TestPlayers.leave(player);
            Minecart cart = h.spawn(EntityType.MINECART, 1, 1, 1);
            h.assertFalse(merchant.startRiding(cart), "it got into the minecart");
            h.runAfterDelay(20, () -> {
                h.assertTrue(merchant.isAlive() && merchant.position().equals(spot), "it moved from " + spot + " to " + merchant.position());
                h.assertTrue(MerchantProfile.LOADER.get(FARM).orElseThrow().name().equals(merchant.getCustomName()), "its name is " + merchant.getCustomName());
                cart.discard();
                merchant.discard();
                h.succeed();
            });
        });
    }

    /** It turns to a player behind it. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void looksAtWhoeverComesNear(GameTestHelper h) {
        whenTicking(h, () -> {
            Merchant merchant = new Merchant(Merchant.TYPE.get(), h.getLevel());
            Vec3 spot = h.absoluteVec(new Vec3(1.5, 1, 2.5));
            merchant.moveTo(spot.x, spot.y, spot.z, 0, 0);
            h.getLevel().addFreshEntity(merchant);
            ServerPlayer player = TestPlayers.join(h);
            player.moveTo(spot.x, spot.y, spot.z - 2);
            h.runAfterDelay(60, () -> {
                try {
                    h.assertTrue(Mth.degreesDifferenceAbs(merchant.yHeadRot, 180) < 5, "its head faces " + merchant.yHeadRot);
                    h.assertTrue(Mth.degreesDifferenceAbs(merchant.yBodyRot, 180) < 5, "its body faces " + merchant.yBodyRot);
                } finally {
                    TestPlayers.leave(player);
                    merchant.discard();
                }
                h.succeed();
            });
        });
    }

    /** /summon takes the merchant as data, and a saved merchant (a world's, a structure's) comes back as itself. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void keepsWhoItIs(GameTestHelper h) {
        whenTicking(h, () -> {
            TestPlayers.run(h, "summon apoc_trade:merchant " + at(h) + " {merchant:\"" + FARM + "\"}");
            Merchant merchant = only(h);
            h.assertTrue(FARM.equals(merchant.merchant()), "summoned as " + merchant.merchant());
            CompoundTag saved = merchant.saveWithoutId(new CompoundTag());
            Merchant again = new Merchant(Merchant.TYPE.get(), h.getLevel());
            again.load(saved);
            h.assertTrue(FARM.equals(again.merchant()), "loaded as " + again.merchant());
            merchant.discard();
            h.succeed();
        });
    }

    /** The remove command takes merchants and nothing else; an unknown merchant is not placed. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void commandsPlaceAndRemove(GameTestHelper h) {
        whenTicking(h, () -> {
            Merchant merchant = placed(h);
            Minecart cart = h.spawn(EntityType.MINECART, 1, 1, 1);
            TestPlayers.run(h, "apoc_trade merchant remove " + merchant.getStringUUID());
            TestPlayers.run(h, "apoc_trade merchant remove " + cart.getStringUUID());
            h.assertTrue(merchant.isRemoved() && !cart.isRemoved(), "only the merchant should be gone");
            TestPlayers.run(h, "apoc_trade merchant place " + at(h) + " apoc_trade:gametest/nobody");
            h.assertTrue(h.getLevel().getEntitiesOfClass(Merchant.class, h.getBounds()).isEmpty(), "an unknown merchant was placed");
            cart.discard();
            h.succeed();
        });
    }

    /** The merchants in the jar each have a faction, something to say, and offers and promotions for its trust. */
    @GameTest(template = EMPTY)
    public static void shippedMerchantsAreComplete(GameTestHelper h) {
        for (String id : List.of("military", "mages", "clinic", "scavengers", "farm", "mechanic", "smith", "outfitter", "sundries")) {
            MerchantProfile p = MerchantProfile.LOADER.get(ApocTrade.id(id)).orElse(null);
            h.assertTrue(p != null, "no merchant " + id);
            h.assertTrue(p.faction().flatMap(Faction.LOADER::get).isPresent() && !p.greetings().isEmpty(), id + " lacks a faction or greetings");
            Shelf shelf = Shelf.LOADER.get(p.shelf()).orElse(null);
            h.assertTrue(shelf != null, id + "'s shelf " + p.shelf() + " did not load");
            for (int level = 2; level <= 3; level++) {
                Condition trust = new TrustCondition(p.faction().get(), level);
                h.assertTrue(shelf.offers().stream().anyMatch(o -> o.condition().equals(Optional.of(trust))), p.shelf() + " has nothing for " + trust);
                int to = level;
                h.assertTrue(Commission.LOADER.entries().values().stream().anyMatch(c -> c.faction().equals(p.faction().get()) && c.promotes() == to),
                        id + " has no promotion to " + level);
            }
        }
        h.succeed();
    }
}
