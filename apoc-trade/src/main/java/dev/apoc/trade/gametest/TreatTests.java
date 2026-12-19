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
 * infirmary. Sheep stand in for companions ({@link TestCompanions}).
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
