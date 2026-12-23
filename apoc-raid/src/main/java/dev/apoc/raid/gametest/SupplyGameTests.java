package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.fx.SmokeColumns;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.extraction.Safehouses;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.loot.LootPrize;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.DropSites;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyCrate;
import dev.apoc.raid.supply.SupplyDrops;
import dev.apoc.raid.supply.SupplyRules;
import dev.apoc.raid.supply.SupplyTheme;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Survivors' supplies (design doc: apoc-raid, supply drops): how they come, what they draw, and what becomes of those left
 * alone. The crates of those tests come down far from the others', where nobody is; time is made to pass with
 * {@link Drop#backdate}.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SupplyGameTests {
    static final String EMPTY = "gametest/empty", ARENA = "gametest/arena";
    private static final String BATCH = "apoc_raid_supply", NOBODY = "apoc_raid_supply_nobody", REFRESH = "apoc_raid_supply_refresh";
    private static final ResourceLocation FOOD = ApocRaid.id("food");
    private static final long MINUTE = 20 * 60;
    private static boolean spawningWas;

    private SupplyGameTests() {}

    static void on(ServerLevel level) {
        ExtractionGameTests.layerOn(level);
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        spawningWas = spawning.get();
        spawning.set(true, level.getServer());
        Supplies.guards = ApocRaid.id("gametest/supply_guards");
    }

    static void off(ServerLevel level) {
        ExtractionGameTests.layerOff(level);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(spawningWas, level.getServer());
        Supplies.guards = Supplies.GUARDS;
        SupplyDrops all = SupplyDrops.of(level.getServer());
        for (Drop drop : all.all()) Supplies.end(level.getServer(), all, drop);
    }

    @BeforeBatch(batch = BATCH)
    public static void on1(ServerLevel level) {
        on(level);
    }

    @AfterBatch(batch = BATCH)
    public static void off1(ServerLevel level) {
        off(level);
    }

    @BeforeBatch(batch = NOBODY)
    public static void on2(ServerLevel level) {
        RaidTestPlayers.leaveAll();
        on(level);
    }

    @AfterBatch(batch = NOBODY)
    public static void off2(ServerLevel level) {
        off(level);
    }

    @BeforeBatch(batch = REFRESH)
    public static void on3(ServerLevel level) {
        on(level);
    }

    @AfterBatch(batch = REFRESH)
    public static void off3(ServerLevel level) {
        off(level);
    }

    /** The defaults, but with both of a round's rolls due at once and this {@code chance}. */
    static SupplyRules due(double chance) {
        SupplyRules d = SupplyRules.DEFAULT;
        return new SupplyRules(true, d.roundMinutes(), 0, 0, 0, 0, chance, 0, d.siteRadius(), d.flareRadius(), d.flareLoudness(), d.loudness(),
                d.waveSize(), d.planeSpeed(), d.fallHeight(), d.fallSpeed(), d.aloneRange(), d.guardMinutes(), d.emptyMinutes(), d.taken(),
                d.jackpot(), d.smokeHeight());
    }

    static Optional<SupplyCrate> crate(ServerLevel level, Drop drop) {
        return drop.crate().map(level::getEntity).filter(SupplyCrate.class::isInstance).map(SupplyCrate.class::cast);
    }

    static List<ItemStack> contents(SearchState search) {
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < search.size(); i++) if (!search.item(i).isEmpty()) all.add(search.item(i).copy());
        return all;
    }

    private static double worth(List<ItemStack> stacks) {
        return stacks.stream().mapToDouble(LootByValue::worth).sum();
    }

    /** A crate comes down at a place of its own, {@code n} thousand blocks from here, where nobody is. */
    private static Drop far(GameTestHelper h, int n) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO).offset(n * 1000 + 8, 0, 3000);
        at = at.offset(8 - (at.getX() & 15), 0, 8 - (at.getZ() & 15));
        SupplyDrops all = SupplyDrops.of(level.getServer());
        Drop drop = Supplies.send(level.getServer(), all, new Supplies.Area(level, at, 0), Optional.of(FOOD), level.getRandom()).orElseThrow();
        // Its chunk is not loaded: its ground is where the flat world's is.
        level.getChunk(at);
        Supplies.comeHere(level, drop, at, RaidConfig.supplies());
        return drop;
    }

    /** Makes the plane be there, and the crate be down, next to at once. */
    static void hurry(ServerLevel level, Drop drop) {
        if (drop.phase() == Drop.Phase.INBOUND && drop.until() > Regions.now(level.getServer())) drop.backdate(drop.until() - Regions.now(level.getServer()));
        if (drop.phase() != Drop.Phase.FALLING) return;
        crate(level, drop).ifPresent(crate -> {
            double top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, drop.pos().getX(), drop.pos().getZ()) + 2;
            if (crate.getY() > top) crate.setPos(crate.getX(), top, crate.getZ());
        });
    }

    static boolean down(ServerLevel level, Drop drop) {
        hurry(level, drop);
        return drop.phase() == Drop.Phase.LANDED;
    }

    private static boolean loaded(ServerLevel level, Drop drop) {
        return level.isPositionEntityTicking(drop.pos());
    }

    static void end(GameTestHelper h, Drop... drops) {
        SupplyDrops all = SupplyDrops.of(h.getLevel().getServer());
        for (Drop drop : drops) if (drop != null) Supplies.end(h.getLevel().getServer(), all, drop);
    }

    // ---- when

    /**
     * A roll that comes due with nobody outside waits: it is neither made nor lost. Once somebody is, it is made: then one
     * is on its way to somewhere in the landing area, and the second roll waits until that one is down. Read back in
     * between, nothing is rolled again.
     */
    @GameTest(template = EMPTY, batch = NOBODY)
    public static void aRollWaitsForSomebodyOutside(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        HolderLookup.Provider registries = server.registryAccess();
        SupplyRules rules = due(1);
        SupplyDrops all = new SupplyDrops();
        Supplies.refresh(server, all, rules);
        h.assertTrue(all.schedule().round() == 1, "no round began");
        ServerPlayer idle = RaidTestPlayers.at(h, 1, 0, 1), watching = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1, 0, 1), player = null;
        try {
            Sorties.abandon(idle);
            watching.setGameMode(GameType.SPECTATOR);
            h.assertTrue(Supplies.outside(server).isEmpty(), "outside: " + Supplies.outside(server));
            h.assertTrue(Supplies.roll(server, all, rules).isEmpty() && all.all().isEmpty(), "a crate comes with nobody outside");
            h.assertTrue(!all.schedule().done(0), "the roll was made with nobody outside");

            all = SupplyDrops.load(all.save(new CompoundTag(), registries), registries);
            Supplies.refresh(server, all, rules);
            h.assertTrue(all.schedule().round() == 1 && !all.schedule().done(0), "loading began a new round, or lost the roll");

            player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1, 0, 1);
            Drop drop = Supplies.roll(server, all, rules).orElse(null);
            h.assertTrue(drop != null && drop.phase() == Drop.Phase.SEEKING, "the roll did not come when somebody was outside");
            h.assertTrue(drop.reach() == rules.siteRadius() && drop.centre().equals(player.blockPosition()), "it comes down within " + drop.reach() + " of " + drop.centre());
            h.assertTrue(SupplyTheme.LOADER.entries().containsKey(drop.theme()), "its theme is " + drop.theme());
            h.assertTrue(all.schedule().done(0) && !all.schedule().done(1), "not the first roll alone was made");
            h.assertTrue(Supplies.roll(server, all, rules).isEmpty() && !all.schedule().done(1), "the second roll came with a crate in the air");

            SupplyDrops back = SupplyDrops.load(all.save(new CompoundTag(), registries), registries);
            Supplies.refresh(server, back, rules);
            h.assertTrue(back.all().size() == 1 && back.all().getFirst().id() == drop.id() && back.all().getFirst().phase() == Drop.Phase.SEEKING,
                    "the crate on its way is lost with the world saved: " + back.all().size());
            h.assertTrue(back.schedule().done(0) && !back.schedule().done(1), "read back, a roll is made again or lost");

            // No luck: made all the same, and not made again.
            SupplyDrops none = new SupplyDrops();
            rules = due(0);
            Supplies.refresh(server, none, rules);
            for (int i = 0; i < 5; i++) Supplies.roll(server, none, rules);
            h.assertTrue(none.all().isEmpty() && none.schedule().done(0) && none.schedule().done(1), "a chance of nothing brought " + none.all().size());
        } finally {
            for (ServerPlayer p : new ServerPlayer[]{idle, watching, player}) if (p != null) RaidTestPlayers.leave(p);
        }
        h.succeed();
    }

    // ---- a flare, all the way

    /**
     * A survivors' flare: it is used up and heard, a plane comes, a crate falls all the way at its speed and lands, loud,
     * near where it was fired, with red smoke over it and the infected called to it; it is searched like any container, and
     * opened it no longer smokes.
     */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void aFlareBringsACrate(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SupplyRules rules = RaidConfig.supplies();
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Supplies.SURVIVOR_FLARE.get(), 2));
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        List<HordeService.Request> waves = new ArrayList<>();
        Surges.setTestHordes(new HordeService() {
            @Override
            public Optional<UUID> request(ServerLevel l, Request request) {
                waves.add(request);
                return Optional.of(UUID.randomUUID());
            }

            @Override
            public boolean dismiss(ServerLevel l, UUID horde) {
                return false;
            }
        });
        Runnable tidy = () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            Surges.setTestHordes(null);
            RaidTestPlayers.leave(player);
        };
        SupplyDrops all = SupplyDrops.of(level.getServer());
        List<Integer> before = all.all().stream().map(Drop::id).toList();
        player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
        Drop drop = all.all().stream().filter(d -> !before.contains(d.id()) && d.centre().equals(player.blockPosition())).findFirst().orElse(null);
        if (drop == null) {
            tidy.run();
            throw new IllegalStateException("the flare brought nothing");
        }
        Vec3[] fell = new Vec3[2];
        long[] when = new long[2];
        new TestWaits.Steps(h, () -> {
            tidy.run();
            end(h, drop);
        }).then(() -> {
            if (drop.phase() == Drop.Phase.INBOUND) hurry(level, drop);
            if (drop.phase() == Drop.Phase.FALLING) {
                crate(level, drop).ifPresent(crate -> {
                    fell[1] = crate.position();
                    when[1] = crate.tickCount;
                    if (fell[0] == null) {
                        fell[0] = fell[1];
                        when[0] = when[1];
                    }
                });
            }
            return drop.phase() == Drop.Phase.LANDED;
        }, "the crate is not down", () -> {
            h.assertTrue(player.getMainHandItem().getCount() == 1, "the flare was not used up: " + player.getMainHandItem());
            h.assertTrue(noises.stream().anyMatch(n -> n.kind().equals(Supplies.FIRE_FLARE) && n.loudness() == (float) rules.flareLoudness()), "the flare is not heard");
            BlockPos at = drop.pos();
            h.assertTrue(Math.abs(at.getX() - player.getBlockX()) <= rules.flareRadius() && Math.abs(at.getZ() - player.getBlockZ()) <= rules.flareRadius(),
                    "it came down at " + at + ", fired at " + player.blockPosition());
            h.assertTrue(at.getY() == level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()), "it is not on the ground");
            h.assertTrue(fell[0] != null && fell[0].y - at.getY() > rules.fallHeight() - 5, "it fell from " + fell[0]);
            double speed = (fell[0].y - fell[1].y) / (when[1] - when[0]) * 20;
            h.assertTrue(Math.abs(speed - rules.fallSpeed()) < 0.3, "it fell " + speed + " blocks a second");
            h.assertTrue(noises.stream().anyMatch(n -> n.kind().equals(Supplies.LANDED) && n.loudness() == 96 && n.pos().closerThan(Vec3.atBottomCenterOf(at), 2)),
                    "its landing is not heard");
            h.assertTrue(SmokeColumns.burning(drop.smoke()), "no smoke over it");

            SupplyCrate crate = crate(level, drop).orElseThrow();
            h.assertTrue(crate.state() == SupplyCrate.State.SHUT, "it is " + crate.state());
            List<ItemStack> inside = contents(crate.search());
            h.assertTrue(!inside.isEmpty(), "it is empty");
            h.assertTrue(crate.search().size() == SupplyTheme.LOADER.entries().get(drop.theme()).rows() * 9, "it has " + crate.search().size() + " slots");

            player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 2);
            Supplies.advance(level.getServer(), all, drop, rules);
            List<HordeService.Request> ours = waves.stream().filter(w -> w.cause().equals(Supplies.LANDED) && w.target().equals(at)).toList();
            h.assertTrue(ours.size() == 1 && ours.getFirst().size() == rules.waveSize(), "it called " + ours);
            Supplies.advance(level.getServer(), all, drop, rules);
            h.assertTrue(waves.stream().filter(w -> w.cause().equals(Supplies.LANDED) && w.target().equals(at)).count() == 1, "it called twice");

            h.assertTrue(SearchHints.of(player, crate).state() == SearchHints.State.SEARCH, "shut, one is told " + SearchHints.of(player, crate));
            crate.interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.containerMenu instanceof SearchMenu, "it is not searched");
            h.assertTrue(drop.opened() && crate.state() == SupplyCrate.State.OPEN, "it is not open");
            h.assertTrue(!SmokeColumns.burning(drop.smoke()), "open, it smokes");
            h.assertTrue(contents(crate.search()).size() == inside.size(), "opening it took things out");
        }).succeed();
    }

    /** Nowhere to come down, one that was called for comes down where the flare was fired; one that comes by itself does not come. */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void oneCalledForAlwaysComes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        SupplyDrops all = SupplyDrops.of(level.getServer());
        List<Integer> before = all.all().stream().map(Drop::id).toList();
        Drop called = null, other = null;
        try {
            h.assertTrue(Supplies.fireFlare(player), "it does not fire");
            called = all.all().stream().filter(d -> !before.contains(d.id()) && d.centre().equals(player.blockPosition())).findFirst().orElseThrow();
            other = Supplies.send(level.getServer(), all, new Supplies.Area(level, player.blockPosition(), 48), Optional.empty(), level.getRandom()).orElseThrow();
            for (Drop drop : List.of(called, other)) {
                drop.searchedEverywhere();
                Supplies.advance(level.getServer(), all, drop, RaidConfig.supplies());
            }
            h.assertTrue(called.phase() == Drop.Phase.INBOUND && called.pos().getX() == player.getBlockX() && called.pos().getZ() == player.getBlockZ(),
                    "called for at " + player.blockPosition() + ", it is " + called.phase() + " to " + called.pos());
            h.assertTrue(all.get(other.id()).isEmpty(), "one nobody called for comes to " + other.pos());
            h.succeed();
        } finally {
            if (called != null) end(h, called);
            if (other != null) end(h, other);
            RaidTestPlayers.leave(player);
        }
    }

    /** No flare off a sortie, under a roof, or when a mod refuses it; and none is used up. */
    @GameTest(template = EMPTY, batch = BATCH, skyAccess = true)
    public static void aFlareIsRefused(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer idle = RaidTestPlayers.at(h, 1.5, 0, 1.5), player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        SupplyDrops all = SupplyDrops.of(level.getServer());
        try {
            Sorties.abandon(idle);
            h.assertTrue(!Supplies.fireFlare(idle), "fired off a sortie");
            SortieTestHooks.refuse = Supplies.FIRE_FLARE;
            h.assertTrue(!Supplies.fireFlare(player), "fired though refused");
            SortieTestHooks.refuse = null;
            h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Supplies.SURVIVOR_FLARE.get(), 2));
            player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().getCount() == 2, "fired under a roof");
            h.assertTrue(all.all().stream().noneMatch(d -> d.centre().equals(player.blockPosition())), "a refused flare brought a crate");
        } finally {
            SortieTestHooks.refuse = null;
            h.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
            RaidTestPlayers.leave(idle);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    // ---- left alone

    /**
     * Left alone while its chunk is not loaded, a crate is guarded after five minutes and emptied after ten all the same,
     * and is found so when somebody comes: the squad by it, nothing in it, no smoke, and its dearest things on the squad's
     * leader, who drops them; nobody else does.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 4 * TestWaits.TIMEOUT)
    public static void leftAloneBanditsEmptyIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        SupplyRules rules = RaidConfig.supplies();
        Drop drop = far(h, 2);
        List<ItemStack> was = new ArrayList<>();
        boolean[] forced = new boolean[1];
        Runnable tidy = () -> {
            if (forced[0]) level.setChunkForced(drop.pos().getX() >> 4, drop.pos().getZ() >> 4, false);
            end(h, drop);
        };
        new TestWaits.Steps(h, tidy).then(() -> down(level, drop), "the crate is not down", () -> {
            was.addAll(contents(crate(level, drop).orElseThrow().search()));
            if (was.size() <= rules.taken()) {
                crate(level, drop).orElseThrow().search().fill(List.of(new ItemStack(Items.DIAMOND, 9), new ItemStack(Items.STICK),
                        new ItemStack(Items.NETHER_STAR), new ItemStack(Items.DIRT), new ItemStack(Items.IRON_INGOT, 3)), 1);
                was.clear();
                was.addAll(contents(crate(level, drop).orElseThrow().search()));
            }
        }).then(() -> !loaded(level, drop) && crate(level, drop).isEmpty(), "the crate's chunk stays loaded", () -> {
            drop.backdate(3 * MINUTE);
            Supplies.advance(server, all, drop, rules);
            h.assertTrue(!drop.guarded(), "guarded too soon");
            drop.backdate(2 * MINUTE);
            Supplies.advance(server, all, drop, rules);
            h.assertTrue(drop.guarded() && !drop.guardsCame() && !drop.emptied(), "not guarded after five minutes, or it was loaded for it");
            h.assertTrue(SmokeColumns.burning(drop.smoke()), "guarded, it does not smoke");
            drop.backdate(5 * MINUTE);
            Supplies.advance(server, all, drop, rules);
            h.assertTrue(drop.emptied() && !drop.stripped(), "not emptied after ten minutes");
            h.assertTrue(!SmokeColumns.burning(drop.smoke()), "emptied, it smokes");
            forced[0] = level.setChunkForced(drop.pos().getX() >> 4, drop.pos().getZ() >> 4, true);
        }).then(drop::stripped, "nobody emptied it once it was loaded", () -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            h.assertTrue(contents(crate.search()).isEmpty() && crate.state() == SupplyCrate.State.OPEN, "it is not empty");
            List<ItemStack> dearest = was.stream().sorted(Comparator.comparingDouble((ItemStack s) -> LootByValue.worth(s)).reversed()).limit(rules.taken()).toList();
            h.assertTrue(drop.loot().size() == rules.taken() && Math.abs(worth(drop.loot()) - worth(dearest)) < 0.01, "they took " + drop.loot() + " of " + was);

            List<Mob> squad = drop.guards().stream().map(level::getEntity).map(Mob.class::cast).toList();
            h.assertTrue(squad.size() == 3, squad.size() + " came");
            for (Mob mob : squad) {
                h.assertTrue(mob != null && mob.isPersistenceRequired() && mob.hasData(Supplies.GUARD), "one of them would not stay");
                h.assertTrue(mob.position().closerThan(crate.position(), 14), "one came " + mob.distanceTo(crate) + " blocks away");
            }
            // Read back in between, they have it still.
            SupplyDrops back = SupplyDrops.load(all.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            h.assertTrue(ItemStack.listMatches(back.get(drop.id()).orElseThrow().loot(), drop.loot()), "what they took is lost with the world saved");

            AABB about = new AABB(drop.pos()).inflate(24);
            List<ItemStack> taken = drop.loot().stream().map(ItemStack::copy).toList();
            squad.get(1).kill();
            h.assertTrue(drop.loot().size() == taken.size(), "another than the leader dropped it");
            squad.getFirst().kill();
            List<ItemStack> dropped = level.getEntitiesOfClass(ItemEntity.class, about).stream().map(ItemEntity::getItem).toList();
            for (ItemStack stack : taken) h.assertTrue(dropped.stream().anyMatch(d -> ItemStack.matches(d, stack)), "their leader did not drop " + stack + ": " + dropped);
            h.assertTrue(drop.loot().isEmpty(), "the leader's things are still to be had");
            level.getEntitiesOfClass(ItemEntity.class, about).forEach(Entity::discard);
        }).succeed();
    }

    /**
     * Somebody there before the crate is as its time alone has made it (its chunk loaded only now), and opening it at once:
     * the squad has been at it all the same, and has what it took. Nothing goes from an open crate.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void openedAtOnceItIsAsTheyLeftIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SupplyRules rules = RaidConfig.supplies();
        Drop drop = far(h, 5);
        new TestWaits.Steps(h, () -> end(h, drop)).then(() -> down(level, drop), "the crate is not down", () -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            crate.search().fill(List.of(new ItemStack(Items.DIAMOND, 9), new ItemStack(Items.STICK), new ItemStack(Items.NETHER_STAR),
                    new ItemStack(Items.DIRT), new ItemStack(Items.IRON_INGOT, 3)), 1);
            // Looked at only, as long as its chunk is not loaded.
            long now = Regions.now(level.getServer()) + 30 * MINUTE;
            h.assertTrue(drop.look(now, false, true, rules) == Drop.Due.GUARDS && drop.look(now, false, true, rules) == Drop.Due.EMPTIED && !drop.stripped(), "it is not due to be emptied");
            ServerPlayer player = RaidTestPlayers.at(h, 0, 0, 0);
            try {
                player.moveTo(crate.getX(), crate.getY(), crate.getZ() + 2);
                crate.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(player.containerMenu instanceof SearchMenu && crate.state() == SupplyCrate.State.OPEN, "it does not open");
                h.assertTrue(contents(crate.search()).isEmpty() && drop.stripped(), "there is still in it: " + contents(crate.search()));
                h.assertTrue(drop.guards().size() == 3 && drop.loot().size() == rules.taken(), drop.guards().size() + " of a squad have " + drop.loot());
                h.assertTrue(!SmokeColumns.burning(drop.smoke()), "it smokes");
            } finally {
                RaidTestPlayers.leave(player);
            }
        }).succeed();
    }

    /** The server went down with the crate's chunk saved, open, but not that it was opened: it is known for open once seen. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void afterACrashAnOpenOneDoesNotSmoke(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SupplyDrops all = SupplyDrops.of(level.getServer());
        Drop drop = far(h, 3);
        new TestWaits.Steps(h, () -> end(h, drop)).then(() -> down(level, drop), "the crate is not down", () -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            Supplies.advance(level.getServer(), all, drop, RaidConfig.supplies());
            h.assertTrue(!drop.opened() && SmokeColumns.burning(drop.smoke()), "shut, it does not smoke");
            CompoundTag saved = crate.saveWithoutId(new CompoundTag());
            saved.putInt("state", SupplyCrate.State.OPEN.ordinal());
            crate.load(saved);
            // Its time alone was up as well: what is in it is not taken from whoever opened it.
            long now = Regions.now(level.getServer()) + 30 * MINUTE;
            drop.look(now, false, true, RaidConfig.supplies());
            drop.look(now, false, true, RaidConfig.supplies());
            int inside = contents(crate.search()).size();
            Supplies.advance(level.getServer(), all, drop, RaidConfig.supplies());
            h.assertTrue(drop.opened() && !SmokeColumns.burning(drop.smoke()), "open, it smokes");
            h.assertTrue(drop.guards().isEmpty() && !drop.stripped() && contents(crate.search()).size() == inside, "open, it was emptied");
        }).succeed();
    }

    /** Come down on water, a crate floats there, with its smoke over the water, and is opened there; put on the bottom, it comes up. */
    @GameTest(template = ARENA, batch = BATCH, skyAccess = true, timeoutTicks = 3 * TestWaits.TIMEOUT)
    public static void onWaterItFloats(GameTestHelper h) {
        floats(h, player -> Supplies.send(player.server, SupplyDrops.of(player.server), new Supplies.Area(player.serverLevel(), player.blockPosition(), 0), Optional.of(FOOD),
                player.getRandom()).orElseThrow());
    }

    /** In {@link #ARENA}: the drop {@code send} sends to a player comes down on water. */
    static void floats(GameTestHelper h, Function<ServerPlayer, Drop> send) {
        ServerLevel level = h.getLevel();
        BlockPos middle = new BlockPos(4, 1, 4), surface = middle.above(3);
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-3, 0, -3), middle.offset(3, 3, 3))) {
            boolean wall = p.getY() == middle.getY() || Math.abs(p.getX() - middle.getX()) == 3 || Math.abs(p.getZ() - middle.getZ()) == 3;
            h.setBlock(p, wall ? Blocks.STONE : Blocks.WATER);
        }
        BlockPos at = h.absolutePos(surface);
        double line = at.getY() + level.getFluidState(at).getHeight(level, at);
        ServerPlayer player = RaidTestPlayers.at(h, 4.5, 5, 4.5);
        Drop drop = send.apply(player);
        Supplies.comeHere(level, drop, at, RaidConfig.supplies());
        Runnable tidy = () -> {
            RaidTestPlayers.leave(player);
            end(h, drop);
            for (BlockPos p : BlockPos.betweenClosed(middle.offset(-3, 0, -3), middle.offset(3, 3, 3))) h.setBlock(p, Blocks.AIR);
        };
        int[] ticks = new int[2];
        double[] low = {Double.MAX_VALUE}, high = {-Double.MAX_VALUE};
        new TestWaits.Steps(h, tidy).then(() -> down(level, drop), "the crate is not down", () -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            h.assertTrue(crate.state() == SupplyCrate.State.SHUT && drop.pos().equals(at), "down at " + drop.pos() + ", not " + at);
            h.assertTrue(SmokeColumns.burning(drop.smoke()), "it does not smoke");
        }).then(() -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            low[0] = Math.min(low[0], crate.getY());
            high[0] = Math.max(high[0], crate.getY());
            return ++ticks[0] > 60;
        }, "it is gone", () -> {
            h.assertTrue(high[0] - low[0] < 0.02 && low[0] > line - 0.5 && high[0] < line, "it goes between " + low[0] + " and " + high[0] + ", with the water at " + line);
            crate(level, drop).orElseThrow().setPos(at.getX() + 0.5, at.getY() - 2, at.getZ() + 0.5);
        }).then(() -> ++ticks[1] > 60, "it is gone", () -> {
            SupplyCrate crate = crate(level, drop).orElseThrow();
            h.assertTrue(Math.abs(crate.getY() - low[0]) < 0.02, "from the bottom it came up to " + crate.getY() + ", not " + low[0]);
            player.moveTo(crate.getX(), crate.getY() + 1, crate.getZ() + 1);
            crate.interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.containerMenu instanceof SearchMenu && drop.opened() && !SmokeColumns.burning(drop.smoke()), "it does not open");
        }).succeed();
    }

    /** With somebody within 64 blocks nobody comes for it; spectators are nobody. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void nobodyComesWithAPlayerNear(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        SupplyRules rules = RaidConfig.supplies();
        Drop drop = far(h, 4);
        new TestWaits.Steps(h, () -> end(h, drop)).then(() -> down(level, drop), "the crate is not down", () -> {
            ServerPlayer player = RaidTestPlayers.at(h, 0, 0, 0);
            try {
                player.moveTo(drop.pos().getX() + 0.5 + 60, drop.pos().getY(), drop.pos().getZ() + 0.5);
                drop.backdate(20 * MINUTE);
                Supplies.advance(server, all, drop, rules);
                h.assertTrue(!drop.guarded(), "bandits came with a player 60 blocks away");
                player.moveTo(drop.pos().getX() + 0.5 + 68, drop.pos().getY(), drop.pos().getZ() + 0.5);
                drop.backdate(4 * MINUTE);
                Supplies.advance(server, all, drop, rules);
                h.assertTrue(!drop.guarded(), "the time before they were there counts too");
                player.moveTo(drop.pos().getX() + 0.5, drop.pos().getY(), drop.pos().getZ() + 0.5);
                player.setGameMode(GameType.SPECTATOR);
                drop.backdate(2 * MINUTE);
                Supplies.advance(server, all, drop, rules);
                h.assertTrue(drop.guarded(), "a spectator keeps the bandits away");
            } finally {
                RaidTestPlayers.leave(player);
            }
        }).succeed();
    }

    // ---- a new map

    /**
     * As a surge ends, the map is new: the crates of the last round are gone with their smoke and their squads, those in
     * chunks not loaded too, once they are.
     */
    @GameTest(template = EMPTY, batch = REFRESH, timeoutTicks = 4 * TestWaits.TIMEOUT)
    public static void aRefreshTakesThemAway(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        SupplyRules rules = RaidConfig.supplies();
        Supplies.refresh(server, all, rules);
        Drop here = far(h, 6), away = far(h, 7);
        List<UUID> squad = new ArrayList<>(), crates = new ArrayList<>();
        long[] ticked = new long[1];
        Runnable tidy = () -> {
            for (Drop drop : List.of(here, away)) level.setChunkForced(drop.pos().getX() >> 4, drop.pos().getZ() >> 4, false);
            end(h, here, away);
        };
        for (Drop drop : List.of(here, away)) level.setChunkForced(drop.pos().getX() >> 4, drop.pos().getZ() >> 4, true);
        new TestWaits.Steps(h, tidy).then(() -> down(level, here) & down(level, away), "the crates are not down", () -> {
            for (Drop drop : List.of(here, away)) {
                drop.backdate(5 * MINUTE);
                Supplies.advance(server, all, drop, rules);
                h.assertTrue(drop.guards().size() == 3, "no squad came");
                squad.addAll(drop.guards());
                crates.add(drop.crate().orElseThrow());
            }
            level.setChunkForced(away.pos().getX() >> 4, away.pos().getZ() >> 4, false);
        }).then(() -> !loaded(level, away) && level.getEntity(crates.get(1)) == null, "the other crate's chunk stays loaded", () -> {
            int smoke = here.smoke();
            h.assertTrue(SmokeColumns.burning(smoke), "no smoke before");
            Supplies.refresh(server, all, rules);
            h.assertTrue(all.get(here.id()).isPresent(), "gone without a new map");
            Regions.endSurge(server);
            Supplies.refresh(server, all, rules);
            h.assertTrue(all.get(here.id()).isEmpty() && all.get(away.id()).isEmpty(), "the last round's crates are kept");
            h.assertTrue(!SmokeColumns.burning(smoke), "it smokes on");
            h.assertTrue(level.getEntity(crates.getFirst()) == null, "the crate is still there");
            for (UUID guard : squad) h.assertTrue(level.getEntity(guard) == null, "one of its squad is still there");
            Mob late = EntityType.ZOMBIE.create(level);
            late.setData(Supplies.GUARD, away.id());
            late.moveTo(here.pos(), 0, 0);
            level.addLegacyChunkEntities(Stream.of(late));
            h.assertTrue(late.isRemoved() && level.getEntity(late.getUUID()) == null, "one of its squad, loaded after that, is not discarded");
            level.setChunkForced(away.pos().getX() >> 4, away.pos().getZ() >> 4, true);
        }).then(() -> loaded(level, away) && level.areEntitiesLoaded(ChunkPos.asLong(away.pos())) && ++ticked[0] > 45,
                "the other crate's chunk does not load", () -> {
            h.assertTrue(level.getEntity(crates.get(1)) == null, "the crate in the unloaded chunk came back");
            for (UUID guard : squad) h.assertTrue(level.getEntity(guard) == null, "one of the squad in the unloaded chunk came back");
        }).succeed();
    }

    // ---- where

    /** Firm, dry, level ground, not a tree, not a building, not the camp; the longer nothing is found the less is asked. */
    @GameTest(template = ARENA, batch = BATCH, skyAccess = true)
    public static void theySeekOpenGround(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos middle = new BlockPos(4, 6, 4), at = h.absolutePos(middle).above();
        Runnable floor = () -> {
            for (BlockPos p : BlockPos.betweenClosed(middle.offset(-2, 0, -2), middle.offset(2, 2, 2))) h.setBlock(p, p.getY() == middle.getY() ? Blocks.STONE : Blocks.AIR);
        };
        try {
            floor.run();
            h.assertTrue(DropSites.fits(level, at, 0, true), "not on level stone");
            for (Block block : List.of(Blocks.WATER, Blocks.LAVA, Blocks.OAK_LOG, Blocks.OAK_FENCE)) {
                h.setBlock(middle, block);
                h.assertTrue(!DropSites.fits(level, at, 3, false), "on " + block);
            }
            h.setBlock(middle, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            h.assertTrue(!DropSites.fits(level, at, 3, false), "on a tree");
            floor.run();
            h.setBlock(middle.offset(1, 1, 0), Blocks.STONE);
            h.assertTrue(!DropSites.fits(level, at, 0, true) && DropSites.fits(level, at, 1, true), "beside a step");
            h.setBlock(middle.offset(1, 2, 0), Blocks.STONE);
            h.assertTrue(!DropSites.fits(level, at, 1, true) && DropSites.fits(level, at, 3, true), "beside a wall");
            floor.run();
            Safehouses.setTestQuery(ExtractionGameTests.safehouses(level, List.of(new SafehouseQuery.Safehouse(at, 20))));
            h.assertTrue(!DropSites.fits(level, at, 3, false), "in a safehouse");
            Safehouses.setTestQuery(null);
            // On the roof of one that changes place; beside it, or far over it, is open ground.
            StandInMovingStructures.stand(level, new BoundingBox(at.below(2)));
            h.assertTrue(!DropSites.fits(level, at, 0, true) && DropSites.fits(level, at, 0, false), "on one that changes place");
            for (Direction side : Direction.Plane.HORIZONTAL) {
                StandInMovingStructures.stand(level, new BoundingBox(at.below(2).relative(side)));
                h.assertTrue(DropSites.fits(level, at, 0, true), "one that changes place is to the " + side);
            }
            StandInMovingStructures.stand(level, new BoundingBox(at.below(7)));
            h.assertTrue(DropSites.fits(level, at, 0, true), "far over one that changes place");
            StandInMovingStructures.clear();
            // In a town the streets will do and the roofs will not, until nothing better has been found.
            ChunkPos here = new ChunkPos(at);
            StandInTowns.with(here::equals, () -> h.assertTrue(DropSites.fits(level, at, 0, true), "in a town's street"));
            StandInTowns.with(here::equals, here::equals, ApocRaid.id("gametest"), () ->
                    h.assertTrue(!DropSites.fits(level, at, 0, true) && DropSites.fits(level, at, 0, false), "on a town's roof"));
            // The same of a house that stands by itself.
            StandInBuildings.stand(level, new BoundingBox(at.below()), true);
            h.assertTrue(!DropSites.fits(level, at, 0, true) && DropSites.fits(level, at, 0, false), "on a lone house's roof");
        } finally {
            StandInBuildings.clear(level, new BoundingBox(at.below()));
            Safehouses.setTestQuery(null);
            StandInMovingStructures.clear();
        }
        h.succeed();
    }

    // ---- what is in them

    /** Every theme has something, in as many slots as it has, nothing mythic; with the jackpot there is one such. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void everyThemeHasSomething(GameTestHelper h) {
        RandomSource random = RandomSource.create(42);
        Map<ResourceLocation, SupplyTheme> themes = SupplyTheme.LOADER.entries();
        h.assertTrue(themes.size() == 7, "themes: " + themes.keySet());
        for (Map.Entry<ResourceLocation, SupplyTheme> theme : themes.entrySet()) {
            int things = 0;
            for (int i = 0; i < 200; i++) {
                List<ItemStack> inside = theme.getValue().fill(0, random);
                things += inside.size();
                h.assertTrue(inside.size() <= theme.getValue().rows() * 9, theme.getKey() + " has " + inside.size() + " things");
                for (ItemStack stack : inside) {
                    h.assertTrue(!stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize(), theme.getKey() + " has " + stack);
                    h.assertTrue(Quality.of(stack) != Quality.MYTHIC, theme.getKey() + " has the mythic " + stack + " without the jackpot");
                }
            }
            h.assertTrue(things >= 200, theme.getKey() + " has " + things / 200.0 + " things on average");
            long mythic = theme.getValue().fill(1, random).stream().filter(s -> Quality.of(s) == Quality.MYTHIC).count();
            h.assertTrue(mythic == 1, theme.getKey() + "'s jackpot is " + mythic + " mythic items");
        }
        // Not even where a pool has some: a theme of nothing else is empty but for the jackpot.
        List<LootPool.Entry> prizes = LootPrize.LOADER.entries().get(SupplyTheme.JACKPOT).items();
        SupplyTheme only = new SupplyTheme(1, 1, 1, List.of(new SupplyTheme.Roll(4, 1, List.of(new SupplyTheme.Choice(1, 2000, List.of(), prizes, false)))));
        h.assertTrue(only.fill(0, random).isEmpty(), "mythic items without the jackpot");
        h.assertTrue(only.fill(1, random).size() == 1, "the jackpot is not one thing");
        Map<ResourceLocation, Integer> drawn = new HashMap<>();
        for (int i = 0; i < 10_000; i++) drawn.merge(SupplyTheme.pick(random).orElseThrow(), 1, Integer::sum);
        h.assertTrue(drawn.keySet().equals(themes.keySet()), "never drawn: " + themes.keySet() + " but " + drawn.keySet());
        h.assertTrue(Math.abs(drawn.get(FOOD) / 10_000.0 - 0.2) < 0.02, "food is " + drawn.get(FOOD) + " of 10000");
        h.succeed();
    }

    // ---- commands

    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCommandSendsOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SupplyDrops all = SupplyDrops.of(level.getServer());
        BlockPos at = h.absolutePos(new BlockPos(1, 0, 1));
        List<Integer> before = all.all().stream().map(Drop::id).toList();
        h.assertTrue(command(h, "here apoc_raid:weapons") == 1, "/apoc_raid supply here failed");
        List<Drop> came = all.all().stream().filter(d -> !before.contains(d.id())).toList();
        h.assertTrue(came.size() == 1, came.size() + " came");
        Drop here = came.getFirst();
        h.assertTrue(here.phase() == Drop.Phase.INBOUND && here.pos().getX() == at.getX() && here.pos().getZ() == at.getZ(), "it is " + here.phase() + " to " + here.pos());
        h.assertTrue(here.theme().equals(ApocRaid.id("weapons")), "it is of " + here.theme());
        h.assertTrue(command(h, "") >= 1, "it is not listed");
        h.assertTrue(command(h, "drop apoc_raid:no_such_theme") == 0, "there is a theme there is not");
        h.assertTrue(command(h, "drop") == 1, "/apoc_raid supply drop failed");
        Drop drop = all.all().getLast();
        h.assertTrue(drop.phase() == Drop.Phase.SEEKING && drop.reach() == RaidConfig.supplies().siteRadius(), "it is " + drop.phase() + " within " + drop.reach());
        end(h, here, drop);
        h.succeed();
    }

    private static int command(GameTestHelper h, String what) {
        CommandSourceStack source = h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel())
                .withPosition(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 0, 1)))).withPermission(2).withSuppressedOutput();
        try {
            return h.getLevel().getServer().getCommands().getDispatcher().execute(("apoc_raid supply " + what).trim(), source);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
