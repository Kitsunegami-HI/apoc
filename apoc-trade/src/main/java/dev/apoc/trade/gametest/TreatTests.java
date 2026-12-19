package dev.apoc.trade.gametest;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.merchant.MerchantProfile;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.service.ServiceView;
import dev.apoc.trade.service.Treat;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Treatment at the nun's (design doc: trade, 治疗): her list has the player and his companions near her, each with what is
 * wrong and its price at the defaults; paying mends the wounds (apoc-medical's work, through the lib's
 * {@code MedicalApi}: here {@link TestMedical} stands in, and what is inside stays), counts towards her faction's trust,
 * and is refused without the money, above the price shown, far from her, for another's companion, by another mod's rule,
 * and, aboard the ark, while its infirmary is out of order ({@link TestArk}); off the ark she treats whatever the
 * infirmary. His companions who are down or held (待救) are listed too, with the charge for bringing them round, and
 * paying brings them round and mends them (lib 1.33.0); not one counted dead (in the infirmary for her revival fee), nor
 * he himself while down. Sheep stand in for companions ({@link TestCompanions}).
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class TreatTests {
    private static final String EMPTY = "gametest/empty";
    /** The nun, and her faction. */
    private static final ResourceLocation CLINIC = ApocTrade.id("clinic");

    private TreatTests() {}

    private static long money(ServerPlayer player) {
        return Accounts.get(player.server).total(player.getUUID());
    }

    private static Merchant nun(GameTestHelper h) {
        Merchant nun = new Merchant(Merchant.TYPE.get(), h.getLevel());
        nun.setMerchant(CLINIC);
        nun.moveTo(h.absoluteVec(new Vec3(0.5, 1, 0.5)));
        h.getLevel().addFreshEntity(nun);
        return nun;
    }

    private static Sheep sheep(GameTestHelper h, double x, double z, UUID owner) {
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(x, 1, z));
        if (owner != null) TestCompanions.own(sheep, owner);
        return sheep;
    }

    /** What the client is sent: the view through its codec. */
    private static List<ServiceView> shown(GameTestHelper h, ShelfMenu menu) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        ShelfView.STREAM_CODEC.encode(buf, menu.view());
        return ShelfView.STREAM_CODEC.decode(buf).services().orElseThrow().stream().filter(s -> s.service().equals(Treat.ID)).toList();
    }

    private static Optional<ServiceView> rowOf(List<ServiceView> rows, LivingEntity patient) {
        return rows.stream().filter(s -> s.slot() == patient.getId()).findFirst();
    }

    private static List<String> text(List<Component> lines) {
        return lines.stream().map(Component::getString).toList();
    }

    /** Whether the row names {@code patient}. */
    private static boolean whoIs(ServiceView row, LivingEntity patient) {
        return row.who().map(Component::getString).equals(Optional.of(patient.getDisplayName().getString()));
    }

    /**
     * At the nun's: he and his companion near her are listed, with their wounds and prices (10.5 points and two injuries:
     * 32 + 30; 4 points, an injury, a part at zero and the lethal wound: 12 + 15 + 100 + 300); a stranger's companion, a
     * hurt sheep nobody owns and his companion who is well are not. Paying for her mends her and leaves what is inside;
     * the money counts towards the clinic's trust. His own, refused one short of the price, is paid at the price when he
     * offers more. Then there is nothing to treat.
     */
    @GameTest(template = EMPTY)
    public static void theNunTreatsHimAndHisCompanion(GameTestHelper h) {
        h.assertTrue(MerchantProfile.LOADER.get(CLINIC).orElseThrow().services().contains(Treat.INSTANCE), "the nun does not treat");
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            Sheep hers = sheep(h, 2.5, 2.5, player.getUUID());
            Sheep well = sheep(h, 2.5, 0.5, player.getUUID());
            Sheep strangers = sheep(h, 0.5, 2.5, UUID.randomUUID());
            Sheep nobodys = sheep(h, 1.5, 2.5, null);
            List<Component> his = List.of(Component.literal("right arm 4/9: heavy bleeding"));
            List<Component> herLines = List.of(Component.literal("left leg 0/10: disabled"), Component.literal("chest 5/14: lethal wound"));
            TestMedical.hurt(player, new MedicalApi.Treatment(10.5f, 2, 0, false, his));
            TestMedical.hurt(hers, new MedicalApi.Treatment(4, 1, 1, true, herLines));
            TestMedical.ill(hers, Set.of("cold", "radiation"));
            for (Sheep other : List.of(strangers, nobodys)) TestMedical.hurt(other, new MedicalApi.Treatment(5, 1, 0, false, List.of()));

            player.interactOn(nun, InteractionHand.MAIN_HAND);
            h.assertTrue(player.containerMenu instanceof ShelfMenu, "the nun's shelf did not open: " + player.containerMenu);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            List<ServiceView> rows = shown(h, menu);
            h.assertTrue(rows.size() == 2, "listed: " + rows);
            ServiceView him = rowOf(rows, player).orElseThrow(() -> new AssertionError("he is not listed: " + rows));
            ServiceView her = rowOf(rows, hers).orElseThrow(() -> new AssertionError("his companion is not listed: " + rows));
            h.assertTrue(him.price() == 62 && text(him.outcome()).equals(text(his)) && whoIs(him, player) && him.wanting().isEmpty(), "his row: " + him);
            h.assertTrue(her.price() == 427 && text(her.outcome()).equals(text(herLines)) && whoIs(her, hers) && her.wanting().isEmpty(), "her row: " + her);
            h.assertFalse(rowOf(rows, well).isPresent() || rowOf(rows, strangers).isPresent() || rowOf(rows, nobodys).isPresent(), "listed: " + rows);

            TradePayloads.receive(player, new TradePayloads.Serve(menu.containerId, Treat.ID, hers.getId(), 427));
            h.assertFalse(TestMedical.wounded(hers), "she was not treated");
            h.assertTrue(TestMedical.inside(hers).equals(Set.of("cold", "radiation")), "what is inside her was touched: " + TestMedical.inside(hers));
            h.assertTrue(money(player) == 573 && Trust.get(player.server).traded(player.getUUID(), CLINIC) == 427,
                    "paid " + (1000 - money(player)) + ", trust " + Trust.get(player.server).traded(player.getUUID(), CLINIC));
            h.assertTrue(TestMedical.wounded(player) && TestMedical.wounded(strangers), "others were treated");

            menu.serve(Treat.ID, player.getId(), 61);
            h.assertTrue(TestMedical.wounded(player) && money(player) == 573, "treated for less than the price");
            menu.serve(Treat.ID, player.getId(), 80);
            h.assertTrue(!TestMedical.wounded(player) && money(player) == 511, "offering 80 for 62: paid " + (573 - money(player)));
            Seller seller = Seller.of(Optional.of(CLINIC), Optional.empty(), List.of(Treat.INSTANCE), nun);
            h.assertTrue(Treat.INSTANCE.offers(player, seller).isEmpty(), "more to treat: " + Treat.INSTANCE.offers(player, seller));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * lib 1.36.0 (the lead, 2026-12-19): a part whose max health surgery off a surgery bed lowered is listed and priced as
     * a part at zero is, 100 at the defaults: his left leg short of its max and 5 points (15 + 100 = 115), his companion's
     * two such parts (200). Paying gives it back (medical's work; {@link TestMedical} stands in), at that price.
     */
    @GameTest(template = EMPTY)
    public static void theNunGivesBackTheMaxSurgeryTook(GameTestHelper h) {
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            Sheep hers = sheep(h, 2.5, 2.5, player.getUUID());
            List<Component> his = List.of(Component.literal("left leg 5.0/10.0: max down to 6.5"));
            TestMedical.hurt(player, new MedicalApi.Treatment(5, 0, 0, false, his, 1));
            TestMedical.hurt(hers, new MedicalApi.Treatment(0, 0, 0, false, List.of(), 2));
            player.interactOn(nun, InteractionHand.MAIN_HAND);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            List<ServiceView> rows = shown(h, menu);
            ServiceView him = rowOf(rows, player).orElseThrow(() -> new AssertionError("he is not listed: " + rows));
            ServiceView her = rowOf(rows, hers).orElseThrow(() -> new AssertionError("his companion is not listed: " + rows));
            h.assertTrue(him.price() == 115 && text(him.outcome()).equals(text(his)), "his row: " + him);
            h.assertTrue(her.price() == 200, "her row: " + her);
            menu.serve(Treat.ID, player.getId(), 115);
            menu.serve(Treat.ID, hers.getId(), 200);
            h.assertTrue(!TestMedical.wounded(player) && !TestMedical.wounded(hers) && money(player) == 1000 - 315, "paid " + (1000 - money(player)));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Whether {@code line} is the charge for bringing one round, at {@code charge}. */
    private static boolean roundLine(Component line, long charge) {
        return line.getContents() instanceof TranslatableContents t && t.getKey().equals("apoc_trade.service.treat.round")
                && t.getArgs().length == 1 && t.getArgs()[0] instanceof Component money && money.getContents() instanceof TranslatableContents m
                && m.getKey().equals("apoc_trade.money") && m.getArgs().length == 1 && String.valueOf(m.getArgs()[0]).equals(String.valueOf(charge));
    }

    /**
     * At the nun's, his companions who have fallen are listed too: one held (待救) with a fracture, a part at zero and the
     * lethal wound (4 points: 12 + 15 + 100 + 300, and 500 to bring her round: 927), one only down with nothing but the
     * lethal wound (300 + 500 = 800), each row the charge first, then what is wrong. Not one counted dead (in the infirmary
     * for her fee), not a stranger's held companion, and not he himself while down. Paying for each brings her round
     * (medical's work; {@link TestMedical} stands in): up, not held, mended; the money counts towards the clinic's trust.
     * Then nobody is listed.
     */
    @GameTest(template = EMPTY)
    public static void theNunBringsHisFallenCompanionsRound(GameTestHelper h) {
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        Sheep held = sheep(h, 2.5, 2.5, player.getUUID()), down = sheep(h, 2.5, 0.5, player.getUUID()), dead = sheep(h, 0.5, 2.5, player.getUUID());
        Sheep strangers = sheep(h, 1.5, 2.5, UUID.randomUUID());
        try {
            Wallet.get().deposit(player.getUUID(), 2000, ApocTrade.id("gametest"));
            List<Component> herLines = List.of(Component.literal("chest 0/14: disabled, lethal wound"), Component.literal("left leg 7/10: fracture"));
            TestMedical.hold(held);
            TestMedical.hurt(held, new MedicalApi.Treatment(4, 1, 1, true, herLines));
            TestMedical.ill(held, Set.of("cold"));
            TestMedical.down(down, true);
            TestMedical.hold(dead);
            TestCompanions.countDead(dead, true);
            TestMedical.hold(strangers);
            Seller seller = Seller.of(Optional.of(CLINIC), Optional.empty(), List.of(Treat.INSTANCE), nun);
            h.assertTrue(Treat.INSTANCE.offers(player, seller).stream().noneMatch(r -> r.slot() == player.getId()), "he is listed, and well");
            TestMedical.hurt(player, new MedicalApi.Treatment(2, 1, 0, false, List.of()));
            TestMedical.down(player, true);

            player.interactOn(nun, InteractionHand.MAIN_HAND);
            h.assertTrue(player.containerMenu instanceof ShelfMenu, "the nun's shelf did not open: " + player.containerMenu);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            List<ServiceView> rows = shown(h, menu);
            h.assertTrue(rows.size() == 2, "listed: " + rows);
            ServiceView her = rowOf(rows, held).orElseThrow(() -> new AssertionError("his held companion is not listed: " + rows));
            ServiceView downs = rowOf(rows, down).orElseThrow(() -> new AssertionError("his downed companion is not listed: " + rows));
            h.assertTrue(her.price() == 927 && whoIs(her, held) && her.wanting().isEmpty(), "her row: " + her);
            h.assertTrue(her.outcome().size() == 3 && roundLine(her.outcome().get(0), 500) && text(her.outcome().subList(1, 3)).equals(text(herLines)),
                    "her row's lines: " + her.outcome());
            h.assertTrue(downs.price() == 800 && downs.outcome().size() == 1 && roundLine(downs.outcome().get(0), 500), "the downed one's row: " + downs);
            h.assertFalse(rowOf(rows, dead).isPresent() || rowOf(rows, strangers).isPresent() || rowOf(rows, player).isPresent(), "listed: " + rows);

            TradePayloads.receive(player, new TradePayloads.Serve(menu.containerId, Treat.ID, held.getId(), 927));
            h.assertTrue(TestMedical.ROUND.contains(held) && !TestMedical.wounded(held), "she was not brought round and mended");
            h.assertFalse(MedicalApi.get().isHeld(held) || MedicalApi.get().isDowned(held), "she is held still, or down");
            h.assertTrue(TestMedical.inside(held).equals(Set.of("cold")), "what is inside her was touched: " + TestMedical.inside(held));
            h.assertTrue(money(player) == 1073 && Trust.get(player.server).traded(player.getUUID(), CLINIC) == 927,
                    "paid " + (2000 - money(player)) + ", trust " + Trust.get(player.server).traded(player.getUUID(), CLINIC));
            menu.serve(Treat.ID, down.getId(), 800);
            h.assertTrue(TestMedical.ROUND.contains(down) && !MedicalApi.get().isDowned(down) && money(player) == 273, "the downed one: paid " + (1073 - money(player)));
            h.assertFalse(TestMedical.ROUND.contains(dead) || TestMedical.ROUND.contains(strangers) || TestMedical.ROUND.contains(player), "others were brought round");
            h.assertTrue(MedicalApi.get().isHeld(dead) && MedicalApi.get().isDowned(player), "others are up");

            h.assertTrue(Treat.INSTANCE.serve(player, seller, dead.getId(), 5000).isPresent() && MedicalApi.get().isHeld(dead) && money(player) == 273,
                    "one counted dead was brought round at the nun's");
            h.assertTrue(Treat.INSTANCE.offers(player, seller).isEmpty(), "more to treat: " + Treat.INSTANCE.offers(player, seller));
        } finally {
            TestCompanions.countDead(dead, false);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Bringing one round is refused as any treatment is, nothing done and nothing paid: without the money (the row says
     * why), for less than the price (the charge counted), and aboard the ark while its infirmary is out of order (the row
     * and the refusal say why).
     */
    @GameTest(template = EMPTY)
    public static void bringingRoundIsRefused(GameTestHelper h) {
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        Sheep held = sheep(h, 2.5, 2.5, player.getUUID());
        try {
            TestMedical.hold(held);
            TestMedical.hurt(held, new MedicalApi.Treatment(4, 1, 1, true, List.of()));
            Seller seller = Seller.of(Optional.of(CLINIC), Optional.empty(), List.of(Treat.INSTANCE), nun);
            Wallet.get().deposit(player.getUUID(), 926, ApocTrade.id("gametest"));
            List<ServiceView> rows = Treat.INSTANCE.offers(player, seller);
            h.assertTrue(rows.size() == 1 && rows.get(0).price() == 927 && rows.get(0).wanting().isPresent(), "one short: " + rows);
            h.assertTrue(Treat.INSTANCE.serve(player, seller, held.getId(), 927).isPresent() && MedicalApi.get().isHeld(held) && money(player) == 926,
                    "brought round one short of the price");
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            h.assertTrue(Treat.INSTANCE.serve(player, seller, held.getId(), 427).isPresent() && MedicalApi.get().isHeld(held) && money(player) == 1926,
                    "brought round for the treatment's price without the charge");

            Component closed = Component.translatable("apoc_trade.service.treat.closed");
            TestArk.disable(true);
            TestArk.aboardIn(h.getLevel().dimension());
            try {
                rows = Treat.INSTANCE.offers(player, seller);
                h.assertTrue(rows.size() == 1 && rows.get(0).wanting().equals(Optional.of(closed)), "aboard, with the infirmary down: " + rows);
                h.assertTrue(Treat.INSTANCE.serve(player, seller, held.getId(), 927).equals(Optional.of(closed)) && MedicalApi.get().isHeld(held)
                        && money(player) == 1926, "aboard with the infirmary down, she was brought round");
            } finally {
                TestArk.disable(false);
                TestArk.aboardIn(null);
            }
            h.assertTrue(Treat.INSTANCE.serve(player, seller, held.getId(), 927).isEmpty() && !MedicalApi.get().isHeld(held) && money(player) == 999,
                    "with the money, the price and the infirmary working, she was not brought round: paid " + (1926 - money(player)));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Refused, nothing done and nothing paid: without the money (the row says why), while the infirmary is out of order
     * (the row and the refusal say why), for his companion more than eight blocks from the nun (counted from her, not
     * him), for a stranger's companion, and by another mod's rule.
     */
    @GameTest(template = EMPTY)
    public static void treatmentIsRefused(GameTestHelper h) {
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        try {
            Sheep hers = sheep(h, 2.5, 2.5, player.getUUID());
            Sheep strangers = sheep(h, 0.5, 2.5, UUID.randomUUID());
            TestMedical.hurt(hers, new MedicalApi.Treatment(4, 1, 1, true, List.of()));
            TestMedical.hurt(strangers, new MedicalApi.Treatment(4, 1, 1, true, List.of()));
            Seller seller = Seller.of(Optional.of(CLINIC), Optional.empty(), List.of(Treat.INSTANCE), nun);

            List<ServiceView> rows = Treat.INSTANCE.offers(player, seller);
            h.assertTrue(rows.size() == 1 && rows.get(0).slot() == hers.getId() && rows.get(0).wanting().isPresent(), "without money: " + rows);
            h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).isPresent() && TestMedical.wounded(hers), "treated without money");
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));

            Component closed = Component.translatable("apoc_trade.service.treat.closed");
            TestArk.disable(true);
            TestArk.aboardIn(h.getLevel().dimension());
            try {
                rows = Treat.INSTANCE.offers(player, seller);
                h.assertTrue(rows.size() == 1 && rows.get(0).wanting().equals(Optional.of(closed)), "aboard, with the infirmary down: " + rows);
                h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).equals(Optional.of(closed)), "the infirmary is down, yet she was served aboard");
                h.assertTrue(TestMedical.wounded(hers) && money(player) == 1000, "treated aboard with the infirmary down");
            } finally {
                TestArk.disable(false);
                TestArk.aboardIn(null);
            }

            Vec3 hisSpot = player.position(), herSpot = hers.position();
            try {
                player.moveTo(nun.getX() + 7, nun.getY(), nun.getZ());
                hers.moveTo(nun.getX() - 7, nun.getY(), nun.getZ());
                h.assertTrue(Treat.patients(player, seller).contains(hers), "seven blocks from the nun and fourteen from him, she is not listed");
                hers.moveTo(nun.getX(), nun.getY(), nun.getZ() + 8.5);
                h.assertTrue(Treat.INSTANCE.offers(player, seller).isEmpty(), "eight and a half blocks from the nun, she is listed");
                h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).isPresent() && TestMedical.wounded(hers), "treated far from the nun");
            } finally {
                player.moveTo(hisSpot);
                hers.moveTo(herSpot);
            }

            h.assertTrue(Treat.INSTANCE.serve(player, seller, strangers.getId(), 427).isPresent() && TestMedical.wounded(strangers), "a stranger's companion treated");
            TestRules.refuse(player.getUUID());
            h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).isPresent() && TestMedical.wounded(hers), "refused, yet treated");
            h.assertTrue(money(player) == 1000, "paid " + (1000 - money(player)));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * In the infirmary or at the nun's: a nun on the surface (not aboard the ark) treats while the infirmary is out of
     * order; the same nun aboard does not, and says why.
     */
    @GameTest(template = EMPTY)
    public static void aNunOffTheArkTreatsWhateverTheInfirmary(GameTestHelper h) {
        Merchant nun = nun(h);
        ServerPlayer player = TestPlayers.join(h);
        TestArk.disable(true);
        try {
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            Sheep hers = sheep(h, 2.5, 2.5, player.getUUID());
            TestMedical.hurt(hers, new MedicalApi.Treatment(4, 1, 1, true, List.of()));
            Seller seller = Seller.of(Optional.of(CLINIC), Optional.empty(), List.of(Treat.INSTANCE), nun);
            List<ServiceView> rows = Treat.INSTANCE.offers(player, seller);
            h.assertTrue(rows.size() == 1 && rows.get(0).wanting().isEmpty(), "off the ark, with the infirmary down: " + rows);
            h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).isEmpty() && !TestMedical.wounded(hers) && money(player) == 573,
                    "off the ark, not treated with the infirmary down: paid " + (1000 - money(player)));

            TestMedical.hurt(hers, new MedicalApi.Treatment(4, 1, 1, true, List.of()));
            TestArk.aboardIn(nun.level().dimension());
            h.assertTrue(Treat.INSTANCE.serve(player, seller, hers.getId(), 427).equals(Optional.of(Component.translatable("apoc_trade.service.treat.closed")))
                    && TestMedical.wounded(hers) && money(player) == 573, "aboard, treated with the infirmary down");
        } finally {
            TestArk.disable(false);
            TestArk.aboardIn(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }
}
