package dev.apoc.trade.gametest;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionCheck;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.commission.GunSpec;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * When commissions are open, how they take turns, whose kills count and on what conditions, and the gunsmith's. Those used
 * are the faction {@code apoc_trade:gametest/scouts}'s, in {@code data/apoc_trade/apoc_trade/commission/gametest/}.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class CommissionRuleTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation SCOUTS = ApocTrade.id("gametest/scouts");

    private static ResourceLocation id(String name) {
        return ApocTrade.id("gametest/" + name);
    }

    private static void with(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            test.accept(player);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static boolean offers(ServerPlayer player, String name) {
        return Commissions.offered(player, SCOUTS).contains(id(name));
    }

    private static boolean act(ServerPlayer player, String name) {
        return Commissions.act(player, SCOUTS, id(name)).success();
    }

    /** Takes it on, whatever it requires. */
    private static void take(GameTestHelper h, ServerPlayer player, String name) {
        h.assertTrue(Commissions.take(player, id(name), Commission.LOADER.get(id(name)).orElseThrow()).success(), "could not take on " + name);
    }

    private static int progress(ServerPlayer player, String name, int goal) {
        return Commissions.progress(player, id(name), Commission.LOADER.get(id(name)).orElseThrow(), goal);
    }

    /** {@code killer} kills a pig {@code far} blocks off. */
    private static void kill(GameTestHelper h, LivingEntity killer, double far, boolean head) {
        Pig pig = h.spawn(EntityType.PIG, 1, 1, 1);
        pig.moveTo(killer.getX() + far, killer.getY(), killer.getZ());
        DamageSource source = killer instanceof ServerPlayer p ? h.getLevel().damageSources().playerAttack(p) : h.getLevel().damageSources().mobAttack(killer);
        if (head) GunMods.hit(pig, true);
        pig.hurt(source, 1000);
        h.assertTrue(pig.isDeadOrDying(), "the pig did not die");
        pig.discard();
    }

    /** Trust, commissions done before, one or the other, and not one any more. */
    @GameTest(template = EMPTY)
    public static void whatItRequiresOpensIt(GameTestHelper h) {
        with(h, player -> {
            h.assertTrue(offers(player, "until") && offers(player, "first"), "what requires nothing yet is not open: " + Commissions.offered(player, SCOUTS));
            h.assertFalse(offers(player, "needs_both") || offers(player, "needs_either"), "open to one who has done nothing");
            h.assertFalse(act(player, "needs_both"), "taken on all the same");
            Trust.get(player.server).add(player.getUUID(), SCOUTS, 500);
            h.assertFalse(offers(player, "needs_both"), "trust alone opened it");
            act(player, "first");
            player.getInventory().add(new ItemStack(Items.STICK));
            h.assertTrue(act(player, "first") && Commissions.done(player, id("first")), "the first was not done");
            h.assertTrue(offers(player, "needs_both") && offers(player, "needs_either"), "still not open: " + Commissions.offered(player, SCOUTS));
            h.assertFalse(offers(player, "until"), "open though it was only until the first was done");
        });
    }

    /** So many at a time, others with the next draw; one done leaves its place empty, and comes again only if it may. */
    @GameTest(template = EMPTY)
    public static void poolsTakeTurns(GameTestHelper h) {
        long now = System.currentTimeMillis();
        try {
            with(h, player -> {
                TradeClock.override(() -> now);
                ResourceLocation pool = id("hourly");
                List<ResourceLocation> drawn = Commissions.drawn(player, pool, SCOUTS);
                h.assertTrue(drawn.size() == 2 && new HashSet<>(drawn).size() == 2 && drawn.equals(Commissions.drawn(player, pool, SCOUTS)), "drew " + drawn);
                h.assertTrue(Commissions.offered(player, SCOUTS).containsAll(drawn), "what was drawn is not offered");
                h.assertTrue(Commissions.drawn(player, pool, id("guild")).isEmpty(), "another faction drew this one's");
                h.assertTrue(Commissions.offered(player, SCOUTS).stream().filter(i -> i.getPath().startsWith("gametest/turn_")).count() == 2, "more are offered than were drawn");

                ResourceLocation one = drawn.get(0), other = drawn.get(1);
                player.getInventory().add(new ItemStack(Items.STICK));
                Commissions.act(player, SCOUTS, one);
                h.assertTrue(Commissions.act(player, SCOUTS, one).success(), "could not finish " + one);
                h.assertTrue(Commissions.offered(player, SCOUTS).stream().filter(i -> i.getPath().startsWith("gametest/turn_")).toList().equals(List.of(other)), "its place was filled");
                Commissions.act(player, SCOUTS, other);

                Set<ResourceLocation> seen = new HashSet<>();
                boolean again = false;
                for (int turn = 1; turn <= 40; turn++) {
                    long then = now + turn * 6 * 3_600_000L;
                    TradeClock.override(() -> then);
                    List<ResourceLocation> next = Commissions.drawn(player, pool, SCOUTS);
                    h.assertTrue(next.size() == 2 && !next.contains(other), "drew " + next + " with " + other + " on hand");
                    again |= next.contains(one);
                    seen.addAll(next);
                }
                h.assertTrue(Commissions.accepted(player, other), "what was taken on went with the draw");
                h.assertTrue(again != one.equals(id("turn_a")), one + (again ? " came again, done though it was" : " never came again"));
            });
        } finally {
            TradeClock.override(null);
        }
    }

    /** A place there was nothing for is filled once something is open; what was drawn before stays. */
    @GameTest(template = EMPTY)
    public static void emptyPlacesFillUp(GameTestHelper h) {
        with(h, player -> {
            List<ResourceLocation> before = Commissions.drawn(player, id("short"), SCOUTS);
            h.assertTrue(before.equals(List.of(id("short_open"))), "drew " + before);
            Trust.get(player.server).add(player.getUUID(), SCOUTS, 500);
            List<ResourceLocation> after = Commissions.drawn(player, id("short"), SCOUTS);
            h.assertTrue(after.equals(List.of(id("short_open"), id("short_trusted"))), "then " + after);
        });
    }

    /** The one of three times the weight comes about half again as often as each of the others. */
    @GameTest(template = EMPTY)
    public static void weightTells(GameTestHelper h) {
        long now = System.currentTimeMillis();
        int[] times = new int[2];
        try {
            with(h, player -> {
                for (int turn = 0; turn < 400; turn++) {
                    long then = now + turn * 6 * 3_600_000L;
                    TradeClock.override(() -> then);
                    List<ResourceLocation> drawn = Commissions.drawn(player, id("hourly"), SCOUTS);
                    if (drawn.contains(id("turn_a"))) times[0]++;
                    if (drawn.contains(id("turn_b"))) times[1]++;
                }
                // Two of four at weights 3, 1, 1, 1: a is drawn 80 times in 100, each other 40.
                h.assertTrue(times[0] > 280 && times[0] < 360 && times[1] > 110 && times[1] < 210, "drawn " + times[0] + " and " + times[1] + " times of 400");
            });
        } finally {
            TradeClock.override(null);
        }
    }

    /** In order, a later goal does not count before the earlier is done, having it in the pocket is not enough. */
    @GameTest(template = EMPTY)
    public static void inOrderOneComesAfterAnother(GameTestHelper h) {
        with(h, player -> {
            act(player, "in_order");
            player.getInventory().add(new ItemStack(Items.STICK));
            kill(h, player, 1, false);
            h.assertTrue(progress(player, "in_order", 1) == 0, "the kill counted before the stick was handed in");
            h.assertTrue(act(player, "in_order") && Commissions.accepted(player, id("in_order")), "the stick was not taken");
            kill(h, player, 1, false);
            h.assertTrue(progress(player, "in_order", 1) == 1 && act(player, "in_order") && Commissions.done(player, id("in_order")), "not done in the end");
        });
    }

    /** What is worn (apoc-gear's slots too) and held as the kill is made. */
    @GameTest(template = EMPTY)
    public static void dressAndGunAreLookedAt(GameTestHelper h) {
        with(h, player -> {
            take(h, player, "dressed");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            kill(h, player, 1, false);
            h.assertTrue(progress(player, "dressed", 0) == 0, "counted without the glasses");
            TestGear.glasses(player, new ItemStack(Items.GLASS_PANE));
            kill(h, player, 1, false);
            h.assertTrue(progress(player, "dressed", 0) == 1, "did not count in full dress");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            kill(h, player, 1, false);
            h.assertTrue(progress(player, "dressed", 0) == 1, "counted with a stick in hand");
        });
    }

    /** Kills of the squad count, players' and companions'; what has to be worn is worn by whoever made it. */
    @GameTest(template = EMPTY)
    public static void theSquadsKillsCount(GameTestHelper h) {
        ServerPlayer mate = TestPlayers.join(h), stranger = TestPlayers.join(h);
        PlayerTeam team = h.getLevel().getScoreboard().addPlayerTeam("t" + mate.getStringUUID().substring(0, 8));
        try {
            with(h, player -> {
                h.getLevel().getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
                h.getLevel().getScoreboard().addPlayerToTeam(mate.getScoreboardName(), team);
                take(h, player, "dressed");
                take(h, stranger, "dressed");
                for (ServerPlayer p : List.of(mate, stranger)) {
                    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
                    p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                    TestGear.glasses(p, new ItemStack(Items.GLASS_PANE));
                }
                kill(h, mate, 1, false);
                h.assertTrue(progress(player, "dressed", 0) == 1, "the squad mate's kill did not count");
                h.assertTrue(progress(stranger, "dressed", 0) == 0, "it counted for a stranger");
                kill(h, stranger, 1, false);
                h.assertTrue(progress(player, "dressed", 0) == 1 && progress(stranger, "dressed", 0) == 1, "a stranger's kill counted");

                Sheep companion = h.spawn(EntityType.SHEEP, 1, 1, 1);
                kill(h, companion, 1, false);
                TestCompanions.own(companion, player.getUUID());
                kill(h, companion, 1, false);
                h.assertTrue(progress(player, "dressed", 0) == 1, "a sheep nobody owns, or one without the dress, counted");
                companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                TestGear.glasses(companion, new ItemStack(Items.GLASS_PANE));
                kill(h, companion, 1, false);
                h.assertTrue(progress(player, "dressed", 0) == 2, "his companion's kill did not count");
                companion.discard();
            });
        } finally {
            h.getLevel().getScoreboard().removePlayerTeam(team);
            TestPlayers.leave(mate);
            TestPlayers.leave(stranger);
        }
    }

    /** What dies of the fire somebody set it on is theirs, as what they strike down is. */
    @GameTest(template = EMPTY)
    public static void whatBurnsToDeathCounts(GameTestHelper h) {
        with(h, player -> {
            take(h, player, "in_order");
            player.getInventory().add(new ItemStack(Items.STICK));
            act(player, "in_order");
            Pig pig = h.spawn(EntityType.PIG, 1, 1, 1);
            pig.hurt(h.getLevel().damageSources().onFire(), 1000);
            pig.discard();
            h.assertTrue(progress(player, "in_order", 1) == 0, "one that caught fire by itself counted");
            pig = h.spawn(EntityType.PIG, 1, 1, 1);
            pig.hurt(h.getLevel().damageSources().playerAttack(player), 1);
            pig.invulnerableTime = 0;
            pig.hurt(h.getLevel().damageSources().onFire(), 1000);
            h.assertTrue(pig.isDeadOrDying() && progress(player, "in_order", 1) == 1, "one they hit, dead of the fire, did not count");
            pig.discard();
        });
    }

    /** One way home is enough for goods asked for one after another. */
    @GameTest(template = EMPTY)
    public static void oneExtractionGoesOnToTheNext(GameTestHelper h) {
        with(h, player -> {
            act(player, "out_in_order");
            player.getInventory().add(new ItemStack(Items.BONE, 1));
            player.getInventory().add(new ItemStack(Items.FEATHER, 3));
            extract(player);
            h.assertTrue(player.getInventory().countItem(Items.BONE) == 0 && player.getInventory().countItem(Items.FEATHER) == 3, "the feather was taken before its turn");
            player.getInventory().add(new ItemStack(Items.BONE, 1));
            extract(player);
            h.assertTrue(player.getInventory().countItem(Items.FEATHER) == 2 && act(player, "out_in_order"), "the feather waits for another sortie");
        });
    }

    private static void extract(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), id("way")));
    }

    /** A pool whose file is broken for now is not over: what was taken from it stays, and what was done in it is remembered. */
    @GameTest(template = EMPTY)
    public static void aBrokenPoolIsNotOver(GameTestHelper h) {
        with(h, player -> {
            ResourceLocation one = Commissions.drawn(player, id("hourly"), SCOUTS).getFirst();
            Commissions.act(player, SCOUTS, one);
            // As it is kept, but of a pool nobody knows.
            Commissions all = Commissions.get(player.server);
            var registries = h.getLevel().registryAccess();
            CompoundTag kept = all.save(new CompoundTag(), registries);
            CompoundTag draws = kept.getCompound(player.getStringUUID()).getCompound("draws");
            for (String desk : List.copyOf(draws.getAllKeys())) {
                draws.put(desk.replace("gametest/hourly", "gametest/no_such_pool"), draws.get(desk));
                draws.remove(desk);
            }
            var storage = player.server.overworld().getDataStorage();
            try {
                storage.set("apoc_trade_commissions", Commissions.load(kept, registries));
                h.assertTrue(Commissions.accepted(player, one), "what was taken on went with the pool's file");
                CompoundTag after = Commissions.get(player.server).save(new CompoundTag(), registries).getCompound(player.getStringUUID()).getCompound("draws");
                h.assertTrue(after.getAllKeys().stream().anyMatch(k -> k.contains("no_such_pool")), "the draw went: " + after);
            } finally {
                storage.set("apoc_trade_commissions", all);
            }
        });
    }

    /** What is only on them is counted, but not ticked as given. */
    @GameTest(template = EMPTY)
    public static void inThePocketIsNotGiven(GameTestHelper h) {
        with(h, player -> {
            ResourceLocation one = id("in_order");
            Commission c = Commission.LOADER.get(one).orElseThrow();
            act(player, "in_order");
            player.getInventory().add(new ItemStack(Items.STICK));
            h.assertTrue(progress(player, "in_order", 0) == 1 && !Commissions.given(player, one, c, 0), "ticked while it is still in the pocket");
            act(player, "in_order");
            h.assertTrue(Commissions.given(player, one, c, 0), "handed in, and not ticked");
        });
    }

    /** Ids that nothing goes by are named: such a commission nobody could ever do, or see. */
    @GameTest(template = EMPTY)
    public static void wrongIdsAreNamed(GameTestHelper h) {
        String kill = "\"goals\": [{\"type\": \"kill\", \"entity\": \"%s\"}]";
        Map<String, String> wrong = new HashMap<>();
        wrong.put("no entity minecraft:zombi", kill.formatted("minecraft:zombi"));
        wrong.put("no entity #apoc_trade:the_ded", kill.formatted("#apoc_trade:the_ded"));
        wrong.put("no advancement minecraft:story/mine_dimond", "\"goals\": [{\"type\": \"advancement\", \"advancement\": \"minecraft:story/mine_dimond\"}]");
        wrong.put("no advancement minecraft:story/no", kill.formatted("minecraft:zombie") + ", \"requires\": [{\"type\": \"apoc:not\", \"condition\": {\"type\": \"apoc:advancement\", \"advancement\": \"minecraft:story/no\"}}]");
        wrong.put("no unlock apoc_trade:chainmale", kill.formatted("minecraft:zombie") + ", \"requires\": [{\"type\": \"apoc_trade:unlocked\", \"unlock\": \"apoc_trade:chainmale\"}]");
        wrong.put("no unlock apoc_trade:no", kill.formatted("minecraft:zombie") + ", \"reward\": {\"type\": \"apoc:all\", \"rewards\": [{\"type\": \"apoc_trade:unlock\", \"unlock\": \"apoc_trade:no\"}]}");
        wrong.forEach((says, rest) -> {
            Commission c = TestPlayers.parse(h, Commission.CODEC, "{\"faction\": \"apoc_trade:farm\", \"title\": \"Test\", " + rest + "}");
            h.assertTrue(CommissionCheck.unknown(h.getLevel().getServer(), c).equals(List.of(says)), rest + ": " + CommissionCheck.unknown(h.getLevel().getServer(), c));
        });
        h.succeed();
    }

    /** From how far, and where the bullet went. */
    @GameTest(template = EMPTY)
    public static void theShotIsLookedAt(GameTestHelper h) {
        with(h, player -> {
            take(h, player, "far_shot");
            take(h, player, "near_head");
            kill(h, player, 4, false);
            h.assertTrue(progress(player, "far_shot", 0) == 0 && progress(player, "near_head", 0) == 0, "4 blocks, not in the head, counted");
            kill(h, player, 6, true);
            h.assertTrue(progress(player, "far_shot", 0) == 1 && progress(player, "near_head", 0) == 0, "6 blocks, in the head: only the far shot counts");
            kill(h, player, 4, true);
            h.assertTrue(progress(player, "near_head", 0) == 1, "4 blocks, in the head, did not count");
        });
    }

    /** By the clock of the world. The time is put back within the tick. */
    @GameTest(template = EMPTY)
    public static void nightIsWhenItIsNight(GameTestHelper h) {
        long before = h.getLevel().getDayTime();
        try {
            with(h, player -> {
                take(h, player, "at_night");
                h.getLevel().setDayTime(6000);
                kill(h, player, 1, false);
                h.assertTrue(progress(player, "at_night", 0) == 0, "counted at noon");
                h.getLevel().setDayTime(18000);
                kill(h, player, 1, false);
                h.assertTrue(progress(player, "at_night", 0) == 1, "did not count at midnight");
            });
        } finally {
            h.getLevel().setDayTime(before);
        }
    }

    /** Conditions go with an advancement too: they are asked at the merchant's. The time is put back within the tick. */
    @GameTest(template = EMPTY)
    public static void anAdvancementMayWaitForNight(GameTestHelper h) {
        long before = h.getLevel().getDayTime();
        ResourceLocation diggers = id("diggers"), one = id("advance_at_night");
        try {
            with(h, player -> {
                Commissions.act(player, diggers, one);
                TestPlayers.run(h, "advancement grant " + TestPlayers.select(player) + " only minecraft:story/mine_diamond");
                h.getLevel().setDayTime(6000);
                h.assertFalse(Commissions.act(player, diggers, one).success(), "counted at noon");
                h.getLevel().setDayTime(18000);
                h.assertTrue(Commissions.act(player, diggers, one).success(), "did not count at midnight");
            });
        } finally {
            h.getLevel().setDayTime(before);
        }
    }

    /** A gun of the test's: what it is is in the stack's own data. */
    private static ItemStack gun(String scope, String muzzle, String grip, int magazine) {
        ItemStack stack = new ItemStack(Items.STRUCTURE_VOID);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString("scope", scope);
            tag.putString("muzzle", muzzle);
            tag.putString("grip", grip);
            tag.putInt("magazine", magazine);
        });
        return stack;
    }

    private static Optional<GunSpec.Build> build(ItemStack stack) {
        if (!stack.is(Items.STRUCTURE_VOID)) return Optional.empty();
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        Map<String, ResourceLocation> attachments = new HashMap<>();
        for (String where : List.of("scope", "muzzle", "grip")) {
            if (!tag.getString(where).isEmpty()) attachments.put(where, ResourceLocation.parse(tag.getString(where)));
        }
        return Optional.of(new GunSpec.Build(ResourceLocation.parse("gametest:rifle"), "rifle", attachments, tag.getInt("magazine")));
    }

    /** The gunsmith's: only the gun made up as asked is taken, with one of the sights that will do, any muzzle, no grip. */
    @GameTest(template = EMPTY, batch = "commission_guns")
    public static void gunsAreMadeToOrder(GameTestHelper h) {
        GunMods.standIn(CommissionRuleTests::build);
        try {
            with(h, player -> {
                act(player, "gun");
                List<ItemStack> wrong = new ArrayList<>(List.of(gun("", "gametest:brake", "", 40), gun("gametest:iron", "gametest:brake", "", 40),
                        gun("gametest:dot", "", "", 40), gun("gametest:dot", "gametest:brake", "gametest:angled", 40), gun("gametest:dot", "gametest:brake", "", 30)));
                for (ItemStack g : wrong) player.getInventory().add(g);
                h.assertFalse(act(player, "gun"), "one of the wrong guns was taken");
                h.assertTrue(player.getInventory().countItem(Items.STRUCTURE_VOID) == wrong.size(), "a gun went all the same");
                player.getInventory().add(gun("gametest:acog", "gametest:brake", "", 45));
                h.assertTrue(act(player, "gun") && Commissions.done(player, id("gun")), "the right gun was not taken");
                h.assertTrue(player.getInventory().countItem(Items.STRUCTURE_VOID) == wrong.size(), "not the right gun went");
            });
        } finally {
            GunMods.standIn(null);
        }
    }

    /** What is in the rig and the backpack is handed in as what is in the pockets is. */
    @GameTest(template = EMPTY)
    public static void goodsComeOutOfTheBackpack(GameTestHelper h) {
        with(h, player -> {
            TestGear.carrying(player, 2, 4);
            TestGear.inside(player, GearQuery.BACKPACK).setStackInSlot(3, new ItemStack(Items.STICK, 5));
            act(player, "first");
            h.assertTrue(progress(player, "first", 0) == 1 && act(player, "first"), "the sticks in the backpack do not count");
            h.assertTrue(TestGear.inside(player, GearQuery.BACKPACK).getStackInSlot(3).getCount() == 4, "one stick of five was to go");
            TestGear.carrying(player, 0, 0);
        });
    }

    /** One given up is forgotten, and can be begun anew. */
    @GameTest(template = EMPTY)
    public static void oneCanBeGivenUp(GameTestHelper h) {
        with(h, player -> {
            h.assertFalse(Commissions.giveUp(player, id("dressed")).success(), "gave up what was not taken on");
            act(player, "in_order");
            player.getInventory().add(new ItemStack(Items.STICK));
            act(player, "in_order");
            h.assertTrue(Commissions.giveUp(player, id("in_order")).success() && !Commissions.accepted(player, id("in_order")), "still on");
            h.assertTrue(offers(player, "in_order") && act(player, "in_order") && progress(player, "in_order", 0) == 0, "what was done is remembered");
        });
    }

    /** The data in the jar hangs together, as far as this server has it, and so does the tests'. */
    @GameTest(template = EMPTY)
    public static void theDataHangsTogether(GameTestHelper h) {
        List<String> problems = CommissionCheck.of(h.getLevel().getServer());
        h.assertTrue(problems.isEmpty(), String.join("; ", problems));
        h.succeed();
    }
}
