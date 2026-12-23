package dev.apoc.raid.gametest;

import dev.apoc.fx.SmokeColumns;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.squad.Squads;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.PodRules;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyCrate;
import dev.apoc.raid.supply.SupplyDrops;
import dev.apoc.raid.supply.SupplyFlareItem;
import dev.apoc.raid.supply.SupplyKit;
import dev.apoc.raid.supply.SupplyRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ark's supply pods (design doc: apoc-raid, supply drops): how they come, whom they are for and what is in them. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SupplyPodGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "apoc_raid_supply_pods", REFRESH = "apoc_raid_supply_pods_refresh";
    private static final ResourceLocation GREEN = ApocRaid.id("green"), BLUE = ApocRaid.id("blue"), GOLD = ApocRaid.id("gold");

    private SupplyPodGameTests() {}

    @BeforeBatch(batch = BATCH)
    public static void on1(ServerLevel level) {
        SupplyGameTests.on(level);
    }

    @AfterBatch(batch = BATCH)
    public static void off1(ServerLevel level) {
        SupplyGameTests.off(level);
    }

    @BeforeBatch(batch = REFRESH)
    public static void on2(ServerLevel level) {
        SupplyGameTests.on(level);
    }

    @AfterBatch(batch = REFRESH)
    public static void off2(ServerLevel level) {
        SupplyGameTests.off(level);
    }

    private static int count(List<ItemStack> all, Predicate<ItemStack> what) {
        return all.stream().filter(what).mapToInt(ItemStack::getCount).sum();
    }

    private static int count(List<ItemStack> all, Item item) {
        return count(all, stack -> stack.is(item));
    }

    private static int special(List<ItemStack> all, Item item) {
        return count(all, stack -> stack.is(item) && !StandInGuns.special(stack).isEmpty());
    }

    private static boolean same(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!ItemStack.matches(a.get(i), b.get(i))) return false;
        return true;
    }

    // ---- a flare, all the way

    /**
     * An ark's flare: used up, heard, smoking in its colour where it was fired; 40 seconds later, what the pod's fall takes
     * counted in, a pod is down beside it, having braked for the last of the way. It is heard half as far as a survivors'
     * crate and calls no wave; its smoke is white; what is in it is seen without a search, as it was packed when the flare
     * was fired. Opened, it no longer smokes.
     */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void aSupplyFlareBringsAPod(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        PodRules rules = RaidConfig.pods();
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.OFF_HAND, StandInGuns.rifle());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Supplies.ARK_FLARES.get(1).get(), 2));
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        Runnable tidy = () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            RaidTestPlayers.leave(player);
        };
        SupplyDrops all = SupplyDrops.of(server);
        List<Integer> before = all.all().stream().map(Drop::id).toList();
        long fired = Regions.now(server);
        player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
        Drop drop = all.all().stream().filter(d -> !before.contains(d.id()) && d.centre().equals(player.blockPosition())).findFirst().orElse(null);
        if (drop == null) {
            tidy.run();
            throw new IllegalStateException("the flare brought nothing");
        }
        List<ItemStack> cargo = drop.cargo().stream().map(ItemStack::copy).toList();
        // What they carry once it is fired is nothing to it.
        player.setItemInHand(InteractionHand.OFF_HAND, StandInGuns.shotgun());
        long[] inbound = {-1};
        List<Double> heights = new ArrayList<>();
        new TestWaits.Steps(h, () -> {
            tidy.run();
            SupplyGameTests.end(h, drop);
        }).then(() -> {
            if (drop.phase() == Drop.Phase.INBOUND) {
                if (inbound[0] < 0) inbound[0] = drop.until() - Regions.now(server);
                SupplyGameTests.hurry(level, drop);
            }
            if (drop.phase() == Drop.Phase.FALLING) SupplyGameTests.crate(level, drop).ifPresent(pod -> heights.add(pod.getY()));
            return drop.phase() == Drop.Phase.LANDED;
        }, "the pod is not down", () -> {
            h.assertTrue(player.getMainHandItem().getCount() == 1, "the flare was not used up: " + player.getMainHandItem());
            h.assertTrue(noises.stream().anyMatch(n -> n.kind().equals(Supplies.FIRE_ARK_FLARE) && n.loudness() == (float) rules.flareLoudness()), "the flare is not heard");
            BlockPos at = drop.pos();
            h.assertTrue(Math.abs(at.getX() - player.getBlockX()) <= rules.radius() && Math.abs(at.getZ() - player.getBlockZ()) <= rules.radius(),
                    "it came down at " + at + ", fired at " + player.blockPosition());
            h.assertTrue(at.getY() == level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()), "it is not on the ground");

            // How long it took: what was waited before, and the fall, as many ticks as it was seen in the air.
            h.assertTrue(heights.getFirst() - at.getY() > rules.fallHeight() - 3, "it fell from " + heights.getFirst());
            h.assertTrue(Math.abs(heights.size() - rules.fallTicks()) <= 3, "it fell for " + heights.size() + " ticks, not " + rules.fallTicks());
            h.assertTrue(Math.abs(inbound[0] + rules.fallTicks() - 20 * rules.delaySeconds()) <= 3 + Math.abs(Regions.now(server) - fired) && inbound[0] <= rules.inboundTicks(),
                    "it is down " + (inbound[0] + rules.fallTicks()) / 20.0 + " seconds after the flare");
            double fast = heights.get(10) - heights.get(11), slow = heights.get(heights.size() - 4) - heights.get(heights.size() - 3);
            h.assertTrue(Math.abs(fast * 20 - rules.fallSpeed()) < 0.3 && Math.abs(slow * 20 - rules.fallSpeed() / 3) < 0.3, "it fell " + fast * 20 + ", then " + slow * 20 + " blocks a second");

            List<NoiseEvent> landings = noises.stream().filter(n -> n.pos().closerThan(Vec3.atBottomCenterOf(at), 2) && (n.kind().equals(Supplies.POD_LANDED) || n.kind().equals(Supplies.LANDED))).toList();
            h.assertTrue(landings.size() == 1 && landings.getFirst().kind().equals(Supplies.POD_LANDED) && landings.getFirst().loudness() == 48, "its landing is heard as " + landings);
            h.assertTrue(!drop.waveOwed(), "it calls a wave");
            h.assertTrue(SmokeColumns.burning(drop.smoke()), "no smoke over it");

            SupplyCrate pod = SupplyGameTests.crate(level, drop).orElseThrow();
            h.assertTrue(pod.kind() == SupplyCrate.Kind.ARK && pod.colour() == 0x3A78C9, "it is " + pod.kind() + ", " + Integer.toHexString(pod.colour()));
            h.assertTrue(count(cargo, Items.IRON_NUGGET) > 0 && count(cargo, Items.GOLD_NUGGET) == 0, "it was not packed for the rifle: " + cargo);
            h.assertTrue(same(cargo, SupplyGameTests.contents(pod.search())), "in it are " + SupplyGameTests.contents(pod.search()) + ", packed were " + cargo);
            h.assertTrue(drop.cargo().isEmpty(), "it is kept twice");
            for (int i = 0; i < pod.search().size(); i++) h.assertTrue(pod.search().revealed(i), "slot " + i + " is to be searched");

            player.moveTo(pod.getX(), pod.getY(), pod.getZ() + 2);
            h.assertTrue(SearchHints.of(player, pod).state() == SearchHints.State.OPEN, "shut, one is told " + SearchHints.of(player, pod));
            int smoke = drop.smoke();
            Supplies.open(pod);
            h.assertTrue(pod.state() == SupplyCrate.State.OPEN && !SmokeColumns.burning(smoke), "opened, it is " + pod.state() + ", or smokes on");
            h.assertTrue(SearchHints.of(player, pod).state() == SearchHints.State.SEARCHED, "open, one is told " + SearchHints.of(player, pod));
        }).succeed();
    }

    /** Come down on water, a pod floats there as a crate does. */
    @GameTest(template = SupplyGameTests.ARENA, batch = BATCH, skyAccess = true, timeoutTicks = 3 * TestWaits.TIMEOUT)
    public static void onWaterAPodFloats(GameTestHelper h) {
        SupplyGameTests.floats(h, player -> Supplies.callPod(player, GREEN, SupplyKit.LOADER.entries().get(GREEN), RaidConfig.pods()));
    }

    /** No ark's flare off a sortie, under a roof, or when a mod refuses it; and none is used up. */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void aSupplyFlareIsRefused(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer idle = RaidTestPlayers.at(h, 1.5, 0, 1.5), player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        try {
            Sorties.abandon(idle);
            h.assertTrue(!Supplies.fireArkFlare(idle, GREEN), "fired off a sortie");
            SortieTestHooks.refuse = Supplies.FIRE_ARK_FLARE;
            h.assertTrue(!Supplies.fireArkFlare(player, GREEN), "fired though refused");
            SortieTestHooks.refuse = null;
            h.assertTrue(!Supplies.fireArkFlare(player, ApocRaid.id("no_such_kit")), "fired for nothing");
            h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Supplies.ARK_FLARES.getFirst().get(), 2));
            player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().getCount() == 2, "fired under a roof");
            h.assertTrue(SupplyDrops.of(level.getServer()).all().stream().noneMatch(d -> d.centre().equals(player.blockPosition())), "a refused flare brought a pod");
        } finally {
            SortieTestHooks.refuse = null;
            h.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
            RaidTestPlayers.leave(idle);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void companionAllowancesAreFiniteAndComeFromLiveSlots(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        var player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        Husk her = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        her.setInvulnerable(true);
        her.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
        StandInCompanions.give(player.getUUID(), List.of(her.getUUID()));
        var api = SupplyPod.get();
        var drop = Supplies.callPod(player, GREEN, kit(100, 0, 0), EXACT);
        new TestWaits.Steps(h, () -> {
            StandInCompanions.clear(player.getUUID());
            her.discard();
            RaidTestPlayers.leave(player);
            SupplyGameTests.end(h, drop);
        }).then(() -> SupplyGameTests.down(level, drop), "no pod", () -> {
            SupplyCrate pod = SupplyGameTests.crate(level, drop).orElseThrow();
            h.assertTrue(api.landed(pod) && !api.landed(her), "must be a landed ark pod");
            var pool = api.offers(player, pod);
            var apples = pool.stream().filter(o -> o.sample().is(Items.APPLE)).findFirst().orElseThrow();
            var loaves = pool.stream().filter(o -> o.sample().is(Items.BREAD)).findFirst().orElseThrow();
            var brick = pool.stream().filter(o -> o.sample().is(Items.BRICK)).findFirst().orElseThrow();
            var rounds = pool.stream().filter(o -> o.kind() == SupplyPod.Kind.AMMO).findFirst().orElseThrow();
            int bread = count(SupplyGameTests.contents(pod.search()), Items.BREAD);
            h.assertTrue(loaves.amount() == bread && apples.amount() == 4 && brick.amount() == 1, "fixed reserve before division");
            h.assertFalse(api.allocate(player, pod, List.of(new SupplyPod.Portion(loaves.index(), her.getUUID(), bread + 1))),
                    "reserved more than the pod had");
            var plan = List.of(new SupplyPod.Portion(apples.index(), her.getUUID(), 2),
                    new SupplyPod.Portion(apples.index(), player.getUUID(), 2),
                    new SupplyPod.Portion(loaves.index(), her.getUUID(), bread - 1),
                    new SupplyPod.Portion(brick.index(), her.getUUID(), 1),
                    new SupplyPod.Portion(rounds.index(), her.getUUID(), rounds.amount()));
            h.assertTrue(api.allocate(player, pod, plan), "valid plan rejected");
            h.assertFalse(api.allocate(player, pod, plan), "a second mark reset the shares");
            var offers = api.offers(player, pod);
            var food = offers.stream().filter(o -> o.sample().is(Items.APPLE)).findFirst().orElseThrow();
            var shared = offers.stream().filter(o -> o.sample().is(Items.BREAD)).findFirst().orElseThrow();
            var single = offers.stream().filter(o -> o.sample().is(Items.BRICK)).findFirst().orElseThrow();
            var ammo = offers.stream().filter(o -> o.kind() == SupplyPod.Kind.AMMO).findFirst().orElseThrow();
            var bag = new ItemStackHandler(1);
            her.setPos(pod.position().add(10, 0, 0));
            h.assertTrue(api.collect(player, pod, her, food.index(), 99, bag) == 0, "remote pickup");
            // In the column beside it, which is level with it wherever it came down.
            her.setPos(pod.position().add(1.2, 0, 0));
            h.assertTrue(her.hasLineOfSight(pod), "she cannot see the pod");
            her.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.shotgun());
            h.assertTrue(api.collect(player, pod, her, ammo.index(), 99, bag) == 0, "took incompatible ammunition");
            bag.setStackInSlot(0, new ItemStack(Items.APPLE, 64));
            h.assertTrue(api.collect(player, pod, her, food.index(), 99, bag) == 0, "full bag took food");
            h.assertTrue(pod.state() == SupplyCrate.State.SHUT, "pod opened without a transfer");
            bag.setStackInSlot(0, new ItemStack(Items.APPLE, 63));
            h.assertTrue(api.collect(player, pod, her, food.index(), 99, bag) == 1, "failed partial transfer");
            h.assertTrue(pod.state() == SupplyCrate.State.OPEN && bag.getStackInSlot(0).getCount() == 64, "lid or bag not updated");
            bag.setStackInSlot(0, ItemStack.EMPTY);
            h.assertTrue(api.collect(player, pod, her, food.index(), 99, bag) == 1, "partial share lost");
            h.assertTrue(api.collect(player, pod, her, food.index(), 99, bag) == 0, "repeated order took player's food");
            h.assertTrue(count(SupplyGameTests.contents(pod.search()), Items.APPLE) == 2, "lost player's food");
            bag.setStackInSlot(0, ItemStack.EMPTY);
            h.assertTrue(api.collect(player, pod, her, shared.index(), 99, bag) == bread - 1, "shared portion did not match stock");
            h.assertTrue(count(SupplyGameTests.contents(pod.search()), Items.BREAD) == 1, "shared reserve missing");
            // A player takes the last brick before the intended recipient arrives.
            for (int i = 0; i < pod.search().size(); i++) {
                if (pod.search().item(i).is(Items.BRICK)) pod.search().setItem(i, ItemStack.EMPTY);
            }
            bag.setStackInSlot(0, ItemStack.EMPTY);
            h.assertTrue(api.collect(player, pod, her, single.index(), 1, bag) == 0 && bag.getStackInSlot(0).isEmpty(),
                    "created an item that was taken by hand");
            var save = SupplyDrops.of(server).save(new CompoundTag(), server.registryAccess());
            var reloaded = SupplyDrops.load(save, server.registryAccess());
            h.assertTrue(reloaded.get(drop.id()).orElseThrow().opened(), "pod did not remember opening");
            var lots = lots(reloaded, drop, server);
            h.assertTrue(lots.size() == 2, "spent shares reappeared or unspent shares disappeared after save");
            for (int i = 0; i < lots.size(); i++) {
                h.assertTrue(lots.getCompound(i).getUUID("for").equals(her.getUUID()), "lost recipient on reload");
            }
        }).succeed();
    }

    /** The lots of {@code drop}'s manifest, as {@code all} saves them. */
    private static ListTag lots(SupplyDrops all, Drop drop, MinecraftServer server) {
        ListTag drops = all.save(new CompoundTag(), server.registryAccess()).getList("drops", Tag.TAG_COMPOUND);
        for (int i = 0; i < drops.size(); i++) {
            if (drops.getCompound(i).getInt("id") == drop.id()) return drops.getCompound(i).getCompound("manifest").getList("lots", Tag.TAG_COMPOUND);
        }
        throw new GameTestAssertException("the drop is not saved");
    }

    /**
     * Two players of a squad, each with companions, so many rifles that it is packed anew with fewer magazines: the
     * manifest has just the ammunition that is in the pod. Whoever of the two gives the first order shares it out for all of
     * them, but not for the other's companions alone; from then on each sees and has fetched what is for his own companions
     * only, by them, on duty and seeing the pod. One has a pistol in hand by then, that fires the same rounds out of other
     * magazines, and her rifle in the other: those for the rifle are hers all the same. A stranger has no part in it.
     */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void eachPlayersCompanionsFetchTheirOwn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        Squads squads = Squads.of(server);
        BlockPos landing = h.absolutePos(BlockPos.ZERO);
        ServerPlayer player = ExtractionGameTests.onSortie(h, landing, 1.5, 0, 1.5), mate = ExtractionGameTests.onSortie(h, landing, 1.5, 0, 1.5);
        ServerPlayer stranger = ExtractionGameTests.onSortie(h, landing, 1.5, 0, 1.5);
        squads.invite(player.getUUID(), mate.getUUID(), 0, 4);
        squads.accept(mate.getUUID(), 0, 4);
        List<Husk> many = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            Husk one = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
            one.setInvulnerable(true);
            one.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
            many.add(one);
        }
        Husk hers = many.get(0), his = many.get(1);
        List<UUID> his1 = List.of(his.getUUID());
        StandInCompanions.give(player.getUUID(), many.stream().filter(one -> one != his).map(Entity::getUUID).toList());
        StandInCompanions.give(mate.getUUID(), his1);
        SupplyPod api = SupplyPod.get();
        Drop drop = Supplies.callPod(player, GREEN, kit(2000, 4, 0), EXACT);
        new TestWaits.Steps(h, () -> {
            for (ServerPlayer one : List.of(player, mate, stranger)) {
                StandInCompanions.clear(one.getUUID());
                squads.leave(one.getUUID());
                RaidTestPlayers.leave(one);
            }
            many.forEach(Entity::discard);
            SupplyGameTests.end(h, drop);
        }).then(() -> SupplyGameTests.down(level, drop), "no pod", () -> {
            SupplyCrate pod = SupplyGameTests.crate(level, drop).orElseThrow();
            List<ItemStack> inside = SupplyGameTests.contents(pod.search());
            int magazines = count(inside, Items.PAPER);
            h.assertTrue(magazines > 0 && magazines < 4 * many.size(), "it was not packed anew: " + magazines + " magazines");
            ListTag lots = lots(SupplyDrops.of(server), drop, server);
            for (Item ammo : List.of(Items.PAPER, Items.IRON_NUGGET)) {
                int listed = 0;
                for (int i = 0; i < lots.size(); i++) {
                    CompoundTag lot = lots.getCompound(i);
                    if (ItemStack.parseOptional(server.registryAccess(), lot.getCompound("sample")).is(ammo)) listed += lot.getInt("remaining");
                }
                h.assertTrue(listed == count(inside, ammo), "the manifest has " + listed + " of " + ammo + ", the pod " + count(inside, ammo));
            }
            h.assertTrue(api.offers(stranger, pod).isEmpty(), "a stranger was offered some");
            // His companion draws her pistol; her rifle goes into the other hand.
            his.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.pistol());
            his.setItemInHand(InteractionHand.OFF_HAND, StandInGuns.rifle());
            SupplyPod.Offer paper = offer(api.offers(player, pod), Items.PAPER), bread = offer(api.offers(player, pod), Items.BREAD);
            h.assertTrue(paper.eligible().contains(his.getUUID()), "with a pistol in hand, magazines for her rifle are not for her");
            h.assertTrue(bread.eligible().containsAll(List.of(player.getUUID(), mate.getUUID(), hers.getUUID(), his.getUUID())), "bread is not for all of them");
            SupplyPod.Portion forHis = new SupplyPod.Portion(paper.index(), his.getUUID(), 2);
            h.assertFalse(api.allocate(player, pod, List.of(forHis)), "shared out with nothing for his own");
            h.assertFalse(api.allocate(stranger, pod, List.of(forHis)), "shared out by a stranger");
            h.assertTrue(api.allocate(player, pod, List.of(forHis, new SupplyPod.Portion(bread.index(), his.getUUID(), 3), new SupplyPod.Portion(bread.index(), hers.getUUID(), 4))), "the plan was refused");
            h.assertTrue(api.offers(player, pod).stream().allMatch(o -> hers.getUUID().equals(o.intended())) && offer(api.offers(player, pod), Items.BREAD).amount() == 4, "the player does not see just his own's: " + api.offers(player, pod));
            h.assertTrue(api.offers(mate, pod).size() == 2 && api.offers(mate, pod).stream().allMatch(o -> his.getUUID().equals(o.intended())), "the mate does not see just his own's: " + api.offers(mate, pod));
            h.assertTrue(api.offers(stranger, pod).isEmpty(), "a stranger sees shares");
            int index = offer(api.offers(mate, pod), Items.PAPER).index();
            ItemStackHandler bag = new ItemStackHandler(4);
            his.setPos(pod.position().add(1.2, 0, 0));
            h.assertTrue(his.hasLineOfSight(pod), "she cannot see the pod");
            h.assertTrue(api.collect(player, pod, his, index, 2, bag) == 0, "fetched for one who is not her player");
            h.assertTrue(api.collect(mate, pod, hers, index, 2, bag) == 0, "fetched by another's companion");
            BlockPos eyes = BlockPos.containing(his.getEyePosition());
            level.setBlockAndUpdate(eyes, Blocks.STONE.defaultBlockState());
            int unseen = api.collect(mate, pod, his, index, 2, bag);
            level.setBlockAndUpdate(eyes, Blocks.AIR.defaultBlockState());
            h.assertTrue(unseen == 0, "fetched without seeing it");
            StandInCompanions.offDuty(mate.getUUID(), 1);
            h.assertTrue(api.collect(mate, pod, his, index, 2, bag) == 0, "fetched off duty");
            StandInCompanions.clear(mate.getUUID());
            h.assertTrue(api.collect(mate, pod, his, index, 2, bag) == 0, "fetched by one no longer his");
            StandInCompanions.give(mate.getUUID(), his1);
            h.assertTrue(api.collect(mate, pod, his, index, 99, bag) == 2 && bag.getStackInSlot(0).is(Items.PAPER) && bag.getStackInSlot(1).is(Items.PAPER), "she did not get her two magazines");
            h.assertTrue(count(SupplyGameTests.contents(pod.search()), Items.PAPER) == magazines - 2, "they did not come out of the pod");
        }).succeed();
    }

    private static SupplyPod.Offer offer(List<SupplyPod.Offer> offers, Item item) {
        return offers.stream().filter(o -> o.sample().is(item)).findFirst().orElseThrow(() -> new GameTestAssertException("no " + item + " in " + offers));
    }

    // ---- what is in it

    /** The pod's rules, without the more or less of what is in it. */
    private static final PodRules EXACT = new PodRules(40, 12, 48, 48, 120, 24, 40, 5, 0);

    private static SupplyKit kit(double worth, int magazines, double special) {
        return new SupplyKit(TextColor.fromRgb(0xFFFFFF),
                new SupplyKit.Ammo(worth, magazines, special, List.of(rounds("incendiary"), rounds("armor_piercing"), rounds("slug"))),
                List.of(line(Items.BREAD, 10), line(Items.BRICK, 1), new SupplyKit.Line(ResourceLocation.parse("no_such_mod:thing"), 3)), List.of(line(Items.APPLE, 2)));
    }

    private static ResourceLocation rounds(String kind) {
        return ResourceLocation.fromNamespaceAndPath("apoc_guns", kind);
    }

    private static SupplyKit.Line line(Item item, int count) {
        return new SupplyKit.Line(BuiltInRegistries.ITEM.getKey(item), count);
    }

    /**
     * There is so much ammunition however many there are: shared evenly by those with a gun, and each one's share by their
     * guns, in hand or not. Full magazines first, as many as there may be; the share of special rounds is in them, then
     * loose; none for a gun no special round is made for. Only what is for each of them grows with their number.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void ammunitionIsSharedOut(GameTestHelper h) {
        double nugget = LootByValue.worth(new ItemStack(Items.IRON_NUGGET)), arrow = LootByValue.worth(new ItemStack(Items.ARROW));
        h.assertTrue(nugget == 2 && arrow == 2 && LootByValue.worth(new ItemStack(Items.GOLD_NUGGET)) == 2, "this test is for prices of 2, not " + nugget + " and " + arrow);
        RandomSource random = RandomSource.create(7);
        List<ServerPlayer> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) four.add(RaidTestPlayers.at(h, 1.5, 0, 1.5));
        try {
            four.get(0).setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
            // The same ammunition twice is one gun's.
            four.get(0).getInventory().setItem(20, StandInGuns.rifle());
            four.get(1).setItemInHand(InteractionHand.OFF_HAND, StandInGuns.shotgun());
            four.get(1).getInventory().setItem(30, StandInGuns.rifle());
            four.get(2).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            four.get(3).getInventory().setItem(4, new ItemStack(Items.CROSSBOW));

            List<ItemStack> alone = kit(240, 2, 0.5).fill(four.subList(0, 1), 0, random);
            h.assertTrue(special(alone, Items.PAPER) == 2 && count(alone, Items.PAPER) == 2, "alone: magazines " + alone);
            h.assertTrue(special(alone, Items.IRON_NUGGET) == 50 && count(alone, Items.IRON_NUGGET) == 110, "alone: rounds " + alone);
            h.assertTrue(count(alone, Items.BREAD) == 10 && count(alone, Items.BRICK) == 1 && count(alone, Items.APPLE) == 2, "alone: the rest " + alone);

            // 80 for each of three: 80 on the rifle; 40 on the shotgun, 40 on the rifle; 80 on the crossbow.
            List<ItemStack> together = kit(240, 2, 0.5).fill(four, 0, random);
            h.assertTrue(special(together, Items.PAPER) == 4 && count(together, Items.PAPER) == 4, "four: magazines " + together);
            h.assertTrue(special(together, Items.IRON_NUGGET) == 10 && count(together, Items.IRON_NUGGET) == 10 + 20 + 10, "four: rounds " + together);
            h.assertTrue(special(together, Items.GOLD_NUGGET) == 10 && count(together, Items.GOLD_NUGGET) == 20, "four: slugs " + together);
            h.assertTrue(count(together, Items.ARROW) == 40, "four: arrows " + together);
            h.assertTrue(count(together, Items.BREAD) == 10 && count(together, Items.BRICK) == 1 && count(together, Items.APPLE) == 8, "four: the rest " + together);
            for (ItemStack stack : together) h.assertTrue(!stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize(), "four: a stack of " + stack);

            // Special rounds for one magazine only: the other has ordinary ones.
            List<ItemStack> some = kit(100, 2, 0.14).fill(four.subList(0, 1), 0, random);
            h.assertTrue(special(some, Items.PAPER) == 1 && count(some, Items.PAPER) == 2, "some: magazines " + some);
            h.assertTrue(special(some, Items.IRON_NUGGET) == 2 && count(some, Items.IRON_NUGGET) == 2 + 38, "some: rounds " + some);
            // Not enough for a magazine: loose, all of it.
            List<ItemStack> few = kit(8, 2, 0).fill(four.subList(0, 1), 0, random);
            h.assertTrue(count(few, Items.PAPER) == 0 && count(few, Items.IRON_NUGGET) == 4, "few: " + few);

            // Eighty magazines do not go in: fewer do, and what would have been in the others is loose.
            List<ItemStack> many = kit(2000, 4, 0).fill(Collections.nCopies(20, four.get(0)), 0, random);
            h.assertTrue(many.size() <= 54 && count(many, Items.PAPER) == 20, "many: " + many.size() + " stacks, magazines " + count(many, Items.PAPER));
            h.assertTrue(count(many, Items.IRON_NUGGET) == 1000 - 20 * StandInGuns.HOLDS && count(many, Items.BREAD) == 10 && count(many, Items.APPLE) == 40, "many: " + many);

            List<ItemStack> unarmed = kit(240, 2, 0.5).fill(four.subList(2, 3), 0, random);
            h.assertTrue(count(unarmed, s -> true) == 10 + 1 + 2, "unarmed: " + unarmed);
        } finally {
            four.forEach(RaidTestPlayers::leave);
        }
        h.succeed();
    }

    /** A fifth more or less of everything in it at most, both and all between, but not of what is for each of them; never nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void thereIsAFifthMoreOrLess(GameTestHelper h) {
        RandomSource random = RandomSource.create(11);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 0, 1.5);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.shotgun());
            Set<Integer> bread = new HashSet<>(), rounds = new HashSet<>();
            double breads = 0;
            for (int i = 0; i < 1000; i++) {
                List<ItemStack> all = kit(200, 2, 0).fill(List.of(player), 0.2, random);
                bread.add(count(all, Items.BREAD));
                rounds.add(count(all, Items.GOLD_NUGGET));
                breads += count(all, Items.BREAD);
                h.assertTrue(count(all, Items.APPLE) == 2, "rations are not exact");
                h.assertTrue(count(all, Items.BRICK) >= 1 && count(all, Items.BRICK) <= 2, "of one thing " + count(all, Items.BRICK));
            }
            h.assertTrue(bread.equals(Set.of(8, 9, 10, 11, 12)), "of ten " + bread);
            h.assertTrue(Math.abs(breads / 1000 - 10) < 0.15, "of ten " + breads / 1000 + " on average");
            h.assertTrue(rounds.stream().allMatch(n -> n >= 80 && n <= 120) && rounds.contains(82) && rounds.contains(118), "of a hundred rounds " + rounds);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** It is for the squad that is outside: whoever stayed at home counts for nothing, nor a companion off duty or not there. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itIsForTheSquadOutside(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Squads squads = Squads.of(level.getServer());
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5), mate = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        ServerPlayer home = RaidTestPlayers.at(h, 1.5, 0, 1.5), stranger = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        Husk hers = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)), resting = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        Drop drop = null;
        try {
            Sorties.abandon(home);
            for (ServerPlayer one : List.of(mate, home)) {
                squads.invite(player.getUUID(), one.getUUID(), 0, 4);
                squads.accept(one.getUUID(), 0, 4);
            }
            StandInCompanions.give(mate.getUUID(), List.of(resting.getUUID(), hers.getUUID(), UUID.randomUUID()));
            StandInCompanions.offDuty(mate.getUUID(), 1);
            hers.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
            for (LivingEntity one : List.of(resting, home, stranger)) one.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.shotgun());
            drop = Supplies.callPod(player, GREEN, kit(100, 0, 0), EXACT);
            h.assertTrue(count(drop.cargo(), Items.APPLE) == 2 * 3, "it is for " + count(drop.cargo(), Items.APPLE) / 2.0 + " of them, not two players and one companion");
            h.assertTrue(count(drop.cargo(), Items.IRON_NUGGET) == 50 && count(drop.cargo(), Items.GOLD_NUGGET) == 0, "not all the ammunition is for the companion's gun: " + drop.cargo());
            h.assertTrue(drop.called() && drop.kind() == SupplyCrate.Kind.ARK && drop.theme().equals(GREEN) && drop.reach() == 12, "it is not on its way to the player");
        } finally {
            StandInCompanions.clear(mate.getUUID());
            for (ServerPlayer one : List.of(player, mate, home, stranger)) {
                squads.leave(one.getUUID());
                RaidTestPlayers.leave(one);
            }
            hers.discard();
            resting.discard();
            if (drop != null) SupplyGameTests.end(h, drop);
        }
        h.succeed();
    }

    /** The three kits are there, each flare's; each has more than the last; and what our own mod has of them is in one. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachFlareHasItsKit(GameTestHelper h) {
        List<ResourceLocation> kits = Supplies.ARK_FLARES.stream().map(flare -> flare.get()).map(SupplyFlareItem::kit).toList();
        h.assertTrue(kits.equals(List.of(GREEN, BLUE, GOLD)) && SupplyKit.LOADER.entries().keySet().equals(Set.copyOf(kits)), "kits: " + kits + " and " + SupplyKit.LOADER.entries().keySet());
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 0, 1.5);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
            int last = 0;
            for (ResourceLocation id : kits) {
                List<ItemStack> all = SupplyKit.LOADER.entries().get(id).fill(List.of(player), 0, RandomSource.create(3));
                int rounds = count(all, Items.IRON_NUGGET) + StandInGuns.HOLDS * count(all, Items.PAPER);
                h.assertTrue(rounds > last, id + " has " + rounds + " rounds, the last had " + last);
                h.assertTrue(id.equals(GREEN) == (special(all, Items.IRON_NUGGET) + special(all, Items.PAPER) == 0), id + " has special rounds, or none: " + all);
                String ration = id.equals(GREEN) ? "ration_can" : "mre_ration";
                h.assertTrue(count(all, BuiltInRegistries.ITEM.get(ApocRaid.id(ration))) == (id.equals(GOLD) ? 2 : 1), id + "'s rations: " + all);
                last = rounds;
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    // ---- kept, and a new map

    /** With the world saved while it is on its way, a pod comes all the same with what is in it; and a pod on the ground is what it was. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itIsKeptWithTheWorld(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        Drop drop = null;
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, StandInGuns.rifle());
            drop = Supplies.callPod(player, GOLD, kit(100, 1, 0.5), RaidConfig.pods());
            List<ItemStack> cargo = List.copyOf(drop.cargo());
            int id = drop.id();
            SupplyDrops back = SupplyDrops.load(SupplyDrops.of(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            Drop read = back.get(id).orElseThrow();
            h.assertTrue(read.called() && read.kind() == SupplyCrate.Kind.ARK && read.theme().equals(GOLD), "read back it is " + read.kind() + " of " + read.theme());
            h.assertTrue(!cargo.isEmpty() && same(cargo, read.cargo()), "read back it has " + read.cargo() + ", not " + cargo);

            // Survivors' supplies do not wait for it, as they do for one another.
            SupplyRules due = SupplyGameTests.due(1);
            SupplyDrops other = new SupplyDrops();
            Supplies.refresh(server, other, due);
            other.add(SupplyCrate.Kind.ARK, level.dimension(), player.blockPosition(), 12, GOLD);
            h.assertTrue(Supplies.roll(server, other, due).isPresent(), "a crate waits for a pod to be down");
            h.assertTrue(Supplies.roll(server, other, due).isEmpty(), "a second crate does not wait for the first");
        } finally {
            RaidTestPlayers.leave(player);
            if (drop != null) SupplyGameTests.end(h, drop);
        }
        h.succeed();
    }

    /** A map refreshed takes the pods away that are down, but not what was called for and is still on its way: that comes. */
    @GameTest(template = EMPTY, batch = REFRESH, skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void aRefreshLeavesWhatIsOnItsWay(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        SupplyRules rules = RaidConfig.supplies();
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        Supplies.refresh(server, all, rules);
        Drop down = Supplies.callPod(player, GREEN, kit(10, 0, 0), RaidConfig.pods());
        Drop[] coming = new Drop[1];
        new TestWaits.Steps(h, () -> {
            RaidTestPlayers.leave(player);
            SupplyGameTests.end(h, down, coming[0]);
        }).then(() -> SupplyGameTests.down(level, down), "the pod is not down", () -> {
            coming[0] = Supplies.callPod(player, GREEN, kit(10, 0, 0), RaidConfig.pods());
            Regions.endSurge(server);
            Supplies.refresh(server, all, rules);
            h.assertTrue(all.get(down.id()).isEmpty(), "the last round's pod is kept");
            h.assertTrue(all.get(coming[0].id()).isPresent() && coming[0].round() == all.schedule().round(), "the pod on its way is lost, or of the last round");
        }).then(() -> SupplyGameTests.down(level, coming[0]), "the pod on its way does not come", () -> {
            Supplies.refresh(server, all, rules);
            h.assertTrue(all.get(coming[0].id()).isPresent() && SupplyGameTests.crate(level, coming[0]).isPresent(), "it is taken away once it is down");
        }).succeed();
    }
}
