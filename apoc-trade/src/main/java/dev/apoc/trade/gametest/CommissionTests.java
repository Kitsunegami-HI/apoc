package dev.apoc.trade.gametest;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Commissions and orders. The ones used are {@code data/apoc_trade/apoc_trade/commission/gametest/}, of the faction
 * {@code apoc_trade:gametest/guild}, whose trust takes 500 for level 2 and 2000, and a promotion, for level 3.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class CommissionTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation GUILD = ApocTrade.id("gametest/guild");
    private static final ResourceLocation DELIVER = ApocTrade.id("gametest/deliver");
    private static final ResourceLocation EXTRACT = ApocTrade.id("gametest/extract");
    private static final ResourceLocation KILL = ApocTrade.id("gametest/kill");
    private static final ResourceLocation ADVANCE = ApocTrade.id("gametest/advance");
    private static final ResourceLocation PROMOTE = ApocTrade.id("gametest/promote");

    private static boolean act(ServerPlayer player, ResourceLocation id) {
        return Commissions.act(player, GUILD, id).success();
    }

    private static int progress(ServerPlayer player, ResourceLocation id) {
        return Commissions.progress(player, id, Commission.LOADER.get(id).orElseThrow(), 0);
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        return player.getInventory().countItem(item);
    }

    /** Taken on, done and handed in, once: the goods are taken, all or a part, and with all of them the reward and the trust come. */
    @GameTest(template = EMPTY)
    public static void goodsAreHandedInOnce(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().add(new ItemStack(Items.STICK, 7));
            h.assertTrue(Commissions.offered(player, GUILD).contains(DELIVER), "not offered: " + Commissions.offered(player, GUILD));
            h.assertFalse(Commissions.offered(player, ApocTrade.id("gametest/farm")).contains(DELIVER), "another faction offers it");
            h.assertFalse(Commissions.act(player, ApocTrade.id("gametest/farm"), DELIVER).success(), "another faction's merchant gave it");
            h.assertTrue(act(player, DELIVER) && Commissions.accepted(player, DELIVER), "could not take it on");
            h.assertTrue(act(player, DELIVER) && count(player, Items.STICK) == 0, "the seven there were were not taken");
            h.assertTrue(Commissions.accepted(player, DELIVER) && count(player, Items.DIAMOND) == 0, "seven of eight sticks were enough");
            h.assertFalse(act(player, DELIVER), "nothing was handed in");
            player.getInventory().add(new ItemStack(Items.STICK, 3));
            h.assertTrue(act(player, DELIVER), "could not hand it in");
            h.assertTrue(count(player, Items.STICK) == 2 && count(player, Items.DIAMOND) == 1, "eight sticks for a diamond went wrong");
            h.assertTrue(Trust.get(player.server).traded(player.getUUID(), GUILD) == 50, "the trust did not come");
            h.assertFalse(Commissions.offered(player, GUILD).contains(DELIVER) || act(player, DELIVER), "it came round again");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What has to come from a sortie is taken on extracting, a part at a time, and only once taken on. */
    @GameTest(template = EMPTY)
    public static void goodsComeOutWithTheExtraction(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().add(new ItemStack(Items.BONE, 3));
            extract(player);
            h.assertTrue(count(player, Items.BONE) == 3, "bones were taken for a commission not taken on");
            act(player, EXTRACT);
            extract(player);
            h.assertTrue(count(player, Items.BONE) == 0 && progress(player, EXTRACT) == 3, "three of five bones: " + progress(player, EXTRACT));
            player.getInventory().add(new ItemStack(Items.BONE, 9));
            extract(player);
            h.assertTrue(count(player, Items.BONE) == 7 && progress(player, EXTRACT) == 5, "two more make five: " + progress(player, EXTRACT));
            h.assertTrue(act(player, EXTRACT), "could not collect");
            h.assertTrue(count(player, Items.BONE) == 7, "the rest were taken too");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static void extract(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), ApocTrade.id("gametest")));
    }

    /** Kills of the right kind count, once it is taken on. */
    @GameTest(template = EMPTY)
    public static void killsCount(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            kill(h, player, EntityType.ZOMBIE);
            act(player, KILL);
            kill(h, player, EntityType.PIG);
            kill(h, player, EntityType.SKELETON);
            h.assertTrue(progress(player, KILL) == 1 && !act(player, KILL), "one undead of two: " + progress(player, KILL));
            kill(h, player, EntityType.ZOMBIE);
            h.assertTrue(act(player, KILL), "two undead were not enough");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static void kill(GameTestHelper h, ServerPlayer player, EntityType<? extends LivingEntity> type) {
        LivingEntity victim = h.spawn(type, 1, 1, 1);
        victim.hurt(h.getLevel().damageSources().playerAttack(player), 1000);
        h.assertTrue(victim.isDeadOrDying(), type + " did not die");
        victim.discard();
    }

    /** An advancement had before counts. */
    @GameTest(template = EMPTY)
    public static void advancementsCount(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            act(player, ADVANCE);
            h.assertFalse(act(player, ADVANCE), "handed in without the advancement");
            TestPlayers.run(h, "advancement grant " + TestPlayers.select(player) + " only minecraft:story/mine_diamond");
            h.assertTrue(act(player, ADVANCE), "the advancement did not count");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A level with a promotion takes the promotion, offered once enough was traded; one without comes by itself. */
    @GameTest(template = EMPTY)
    public static void promotionsRaiseTrust(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Trust.get(player.server).add(player.getUUID(), GUILD, 1999);
            h.assertTrue(Trust.level(player, GUILD) == 2, "level 2 takes no promotion, yet it is " + Trust.level(player, GUILD));
            h.assertFalse(Commissions.offered(player, GUILD).contains(PROMOTE), "offered too early");
            Trust.get(player.server).add(player.getUUID(), GUILD, 1);
            h.assertTrue(Trust.level(player, GUILD) == 2, "level 3 came without the promotion");
            h.assertTrue(Commissions.offered(player, GUILD).get(0).equals(PROMOTE), "not offered first: " + Commissions.offered(player, GUILD));
            act(player, PROMOTE);
            player.getInventory().add(new ItemStack(Items.STICK));
            h.assertTrue(act(player, PROMOTE) && Trust.level(player, GUILD) == 3, "the promotion did not raise it");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The day's orders, which every merchant has. */
    static List<ResourceLocation> orders(ServerPlayer player) {
        return Commissions.drawn(player, ApocTrade.id("daily"), GUILD);
    }

    /** Three orders a day, the same all day and at every faction's merchant; at midnight those done and begun are gone. */
    @GameTest(template = EMPTY)
    public static void ordersAreForTheDay(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        long now = System.currentTimeMillis();
        try {
            TradeClock.override(() -> now);
            List<ResourceLocation> orders = orders(player);
            h.assertTrue(orders.size() == 3 && orders.equals(orders(player)), "today's orders: " + orders);
            for (ResourceLocation faction : List.of(GUILD, ApocTrade.id("gametest/farm"))) {
                h.assertTrue(Commissions.offered(player, faction).containsAll(orders), faction + " has not all of " + orders);
            }
            h.assertTrue(act(player, orders.get(0)), "could not take the order on");
            boolean others = false;
            for (int day = 1; day <= 10; day++) {
                long then = now + day * 86_400_000L;
                TradeClock.override(() -> then);
                others |= !orders.equals(orders(player));
                h.assertFalse(Commissions.accepted(player, orders.get(0)), "yesterday's order is still on");
            }
            h.assertTrue(others, "the orders are the same every day");
        } finally {
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The merchant's menu shows them and the packet acts on them; a refused player gets nowhere. */
    @GameTest(template = EMPTY)
    public static void commissionsGoThroughTheMenu(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.empty(), List.of(), p -> true);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            ShelfView view = menu.view();
            h.assertTrue(view.commissions().stream().anyMatch(c -> c.id().equals(DELIVER) && !c.accepted()), "not shown: " + view.commissions());
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            ShelfView.STREAM_CODEC.encode(buf, view);
            List<CommissionView> back = ShelfView.STREAM_CODEC.decode(buf).commissions();
            h.assertTrue(back.size() == view.commissions().size() && back.get(0).id().equals(view.commissions().get(0).id()), "lost on the wire: " + back);

            TradePayloads.receive(player, new TradePayloads.Commission(menu.containerId, DELIVER, false));
            h.assertTrue(Commissions.accepted(player, DELIVER), "the packet did not take it on");
            menu.commission(DELIVER, true);
            h.assertFalse(Commissions.accepted(player, DELIVER), "it could not be given up");
            TestRules.refuse(player.getUUID());
            h.assertFalse(act(player, KILL) || Commissions.accepted(player, KILL), "a refused player took one on");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What is taken on, how far it is and what is done is kept with the world. */
    @GameTest(template = EMPTY)
    public static void commissionsAreKept(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            act(player, KILL);
            kill(h, player, EntityType.ZOMBIE);
            act(player, DELIVER);
            player.getInventory().add(new ItemStack(Items.STICK, 8));
            act(player, DELIVER);
            CompoundTag saved = Commissions.get(player.server).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag again = Commissions.load(saved, h.getLevel().registryAccess()).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag mine = again.getCompound(player.getStringUUID());
            h.assertTrue(mine.equals(saved.getCompound(player.getStringUUID())), "saved as " + saved + ", loaded as " + again);
            h.assertTrue(mine.getCompound("taken").getCompound(KILL.toString()).getIntArray("done")[0] == 1
                    && mine.getList("done", Tag.TAG_STRING).contains(StringTag.valueOf(DELIVER.toString())), "kept: " + mine);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }
}
