package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.corpse.MobCorpse;
import dev.apoc.raid.loot.CorpseLoot;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What elites and bosses leave (decided item 58): here the stray, which the GameTests count among the elites. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class MobCorpseGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "apoc_raid_mob_corpse";

    private MobCorpseGameTests() {}

    /** Kills one of a {@code kind}, which also drops what another mod put among its drops, and returns the corpses it left. */
    private static List<MobCorpse> die(GameTestHelper h, EntityType<? extends Mob> kind) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 2, 0, 2)) h.setBlock(p, Blocks.STONE);
        Mob mob = h.spawnWithNoFreeWill(kind, 1, 1, 1);
        CorpseTestHooks.addDrop = true;
        try {
            mob.kill();
        } finally {
            CorpseTestHooks.addDrop = false;
        }
        return h.getLevel().getEntitiesOfClass(MobCorpse.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(3));
    }

    private static MobCorpse eliteCorpse(GameTestHelper h) {
        List<MobCorpse> corpses = die(h, EntityType.STRAY);
        h.assertTrue(corpses.size() == 1, "an elite left " + corpses.size() + " corpses");
        return corpses.getFirst();
    }

    /** The slot it holds what another mod had it drop in, or -1. */
    private static int dropped(MobCorpse corpse) {
        SearchState search = corpse.search();
        for (int i = 0; i < search.size(); i++) if (search.item(i).is(CorpseTestHooks.DROP)) return i;
        return -1;
    }

    /**
     * An elite leaves a corpse with all it dropped in it, another mod's things too. It is there to open once the elite is
     * done dying, and whoever opens it searches it. Any other monster drops things as ever.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void anEliteLeavesACorpse(GameTestHelper h) {
        h.assertTrue(die(h, EntityType.ZOMBIE).isEmpty(), "a zombie left a corpse");
        h.assertItemEntityCountIs(CorpseTestHooks.DROP, new BlockPos(1, 1, 1), 3, 1);
        h.killAllEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class);

        MobCorpse corpse = eliteCorpse(h);
        h.assertTrue(corpse.mob().filter(EntityType.STRAY::equals).isPresent(), "it is the corpse of " + corpse.mob());
        int slot = dropped(corpse);
        h.assertTrue(slot >= 0, "what another mod had it drop is not in it");
        h.assertItemEntityNotPresent(CorpseTestHooks.DROP);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        corpse.interact(player, InteractionHand.MAIN_HAND);
        h.assertTrue(!corpse.isPickable() && player.containerMenu == player.inventoryMenu, "it opens while the elite is still falling");
        h.runAfterDelay(MobCorpse.DYING_TICKS + 5, () -> {
            try {
                h.assertTrue(corpse.isPickable(), "it cannot be aimed at once the elite is gone");
                corpse.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(player.containerMenu instanceof SearchMenu menu && menu.target() == corpse, "it does not open");
                h.assertFalse(corpse.search().visibleTo(slot, player), "what it holds is seen without searching");
            } finally {
                RaidTestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    /**
     * Besides what it dropped, it holds things worth a budget of its own: an elite's twice a plain container's, more or
     * less by the place, of weapons, gear, goods and valuables. Of two files that name it the better counts.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void anElitesCorpseIsWorthSearching(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        CorpseLoot elite = CorpseLoot.of(EntityType.STRAY).orElseThrow();
        h.assertTrue(elite.value() == 2 && elite.sorts().equals(List.of("weapon", "gear", "goods", "valuables")), "an elite's corpse holds " + elite);
        h.assertTrue(CorpseLoot.of(EntityType.HUSK).orElseThrow().value() == 1, "a husk's corpse holds " + CorpseLoot.of(EntityType.HUSK));
        h.assertTrue(CorpseLoot.of(EntityType.ZOMBIE).isEmpty() && CorpseLoot.roll(level, at, EntityType.ZOMBIE, 1, RandomSource.create(1)).isEmpty(), "a zombie's holds something");

        Set<Item> may = LootPool.LOADER.entries().values().stream().filter(pool -> elite.sorts().contains(pool.sort())).flatMap(pool -> pool.items().stream())
                .map(e -> e.item().getItem()).collect(Collectors.toSet());
        RandomSource random = RandomSource.create(1);
        double sum = 0;
        for (int i = 0; i < 200; i++) {
            List<ItemStack> loot = CorpseLoot.roll(level, at, EntityType.STRAY, 1, random);
            h.assertTrue(!loot.isEmpty() && loot.stream().allMatch(s -> may.contains(s.getItem())), "an elite's corpse held " + loot);
            sum += LootValueGameTests.worth(loot, LootPool.LOADER.entries().values().stream().flatMap(pool -> pool.items().stream()).toList());
        }
        // Forty, in the wilds.
        h.assertTrue(sum / 200 > 40 * 0.7 * 0.7 && sum / 200 < 40 * 0.7 * 1.1, "an elite's corpse is worth " + sum / 200 + " on average");

        SearchState search = eliteCorpse(h).search();
        int things = 0;
        for (int i = 0; i < search.size(); i++) if (may.contains(search.item(i).getItem())) things++;
        h.assertTrue(things > 0, "besides what it dropped, an elite's corpse holds nothing");
        h.succeed();
    }

    /** In a building that says its tier it is worth what that makes it, not its region: each tier over the first adds a tenth. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itGoesByItsBuildingsTier(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BoundingBox box = BoundingBox.fromCorners(h.absolutePos(BlockPos.ZERO), h.absolutePos(new BlockPos(2, 2, 2)));
        int region = Regions.forLoot(level, box.getCenter()).tier(), own = region < 3 ? 5 : 1;
        double plain = worth(h);
        StandInBuildings.standOfTier(box, own);
        try {
            double times = worth(h) / plain, wanted = (1 + 0.1 * (own - 1)) / (1 + 0.1 * (region - 1));
            h.assertTrue(Math.abs(wanted - 1) > 0.15 && Math.abs(times / wanted - 1) < 0.15,
                    "in a building of tier " + own + " a corpse is worth " + times + " times one in a region of tier " + region + ", not " + wanted);
        } finally {
            StandInBuildings.clear(level, box);
        }
        h.succeed();
    }

    /** What an elite's corpse here is worth besides what it dropped, on the average of many. */
    private static double worth(GameTestHelper h) {
        List<LootPool.Entry> pool = LootPool.LOADER.entries().values().stream().filter(p -> CorpseLoot.of(EntityType.STRAY).orElseThrow().sorts().contains(p.sort()))
                .flatMap(p -> p.items().stream()).toList();
        double sum = 0;
        int all = 250;
        for (int i = 0; i < all; i++) {
            SearchState search = eliteCorpse(h).search();
            for (int slot = 0; slot < search.size(); slot++) {
                ItemStack stack = search.item(slot);
                if (pool.stream().anyMatch(e -> ItemStack.isSameItemSameComponents(e.item(), stack))) sum += LootValueGameTests.worth(List.of(stack), pool);
            }
            for (Entity left : h.getLevel().getEntities((Entity) null, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(3))) left.discard();
        }
        return sum / all;
    }

    /** It is gone once it is emptied, and not before. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void goneOnceEmptied(GameTestHelper h) {
        MobCorpse corpse = eliteCorpse(h);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            corpse.closedBy(player);
            h.assertFalse(corpse.isRemoved(), "closed with things in it, it is gone");
            corpse.search().clear();
            corpse.closedBy(player);
            h.assertTrue(corpse.isRemoved(), "emptied, it is still there");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** It is gone after mobLifetimeMinutes, with what is in it, and is there until then. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 120)
    public static void goneAfterItsTime(GameTestHelper h) {
        MobCorpse corpse = eliteCorpse(h);
        corpse.backdate((RaidConfig.mobCorpseLifetimeMinutes() * 60L - 10) * 20);
        h.runAfterDelay(45, () -> {
            h.assertFalse(corpse.isRemoved(), "it is gone before its time");
            corpse.backdate(10 * 20);
            h.runAfterDelay(25, () -> {
                h.assertTrue(corpse.isRemoved(), "it outlived its time");
                h.assertItemEntityNotPresent(CorpseTestHooks.DROP);
                h.succeed();
            });
        });
    }

    /** The end of a surge clears it away. A batch of its own: surges end everywhere. */
    @GameTest(template = EMPTY, batch = "apoc_raid_mob_corpse_surge", timeoutTicks = 120)
    public static void goneWhenASurgeEnds(GameTestHelper h) {
        MobCorpse corpse = eliteCorpse(h);
        h.runAfterDelay(45, () -> {
            h.assertFalse(corpse.isRemoved(), "it is gone with no surge");
            Regions.endSurge(h.getLevel().getServer());
            h.runAfterDelay(25, () -> {
                h.assertTrue(corpse.isRemoved(), "it outlived the surge");
                h.succeed();
            });
        });
    }

    /** One put there by a command, that says no epoch, is of the one it is put there in: it stays, and goes as that ends. */
    @GameTest(template = EMPTY, batch = "apoc_raid_mob_corpse_put_there", timeoutTicks = 120)
    public static void onePutThereIsOfItsEpoch(GameTestHelper h) {
        Regions.endSurge(h.getLevel().getServer());
        CompoundTag said = eliteCorpse(h).saveWithoutId(new CompoundTag());
        for (String key : List.of("epoch", "UUID")) said.remove(key);
        MobCorpse corpse = new MobCorpse(Corpses.MOB.get(), h.getLevel());
        corpse.load(said);
        h.getLevel().addFreshEntity(corpse);
        h.runAfterDelay(45, () -> {
            h.assertFalse(corpse.isRemoved(), "it is gone at once");
            Regions.endSurge(h.getLevel().getServer());
            h.runAfterDelay(25, () -> {
                h.assertTrue(corpse.isRemoved(), "it outlived the epoch");
                h.succeed();
            });
        });
    }

    /** Saved and read again, it is what it was. */
    /**
     * A corpse is titled what the dead one was called, where that is other than its kind (a boss's own name: every boss is of
     * one type); a name given it comes first; and that is kept as it is saved.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itIsCalledWhatItWas(GameTestHelper h) {
        Villager farmer = h.spawnWithNoFreeWill(EntityType.VILLAGER, 1, 1, 1); // called by its trade, not its kind
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 1, 1);
        Component called = MobCorpse.calledOf(farmer);
        h.assertTrue(called != null && called.equals(farmer.getName()), "a villager's corpse would be called " + called);
        h.assertTrue(MobCorpse.calledOf(zombie) == null, "a zombie's corpse would be called " + MobCorpse.calledOf(zombie));
        zombie.setCustomName(Component.literal("Bob"));
        h.assertTrue(MobCorpse.calledOf(zombie) == null, "a named zombie's corpse would be called other than its name");
        MobCorpse corpse = eliteCorpse(h);
        CompoundTag saved = corpse.saveWithoutId(new CompoundTag());
        saved.putString("called", Component.Serializer.toJson(called, h.getLevel().registryAccess()));
        MobCorpse copy = new MobCorpse(Corpses.MOB.get(), h.getLevel());
        copy.load(saved);
        h.assertTrue(copy.saveWithoutId(new CompoundTag()).getString("called").equals(saved.getString("called")), "it lost what it was called");
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            Component title = copy.searchTitle(player);
            h.assertTrue(title != null && title.getContents() instanceof TranslatableContents t && t.getArgs().length == 1 && called.equals(t.getArgs()[0]),
                    "its title is " + title);
        } finally {
            RaidTestPlayers.leave(player);
        }
        farmer.discard();
        zombie.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = BATCH)
    public static void survivesASave(GameTestHelper h) {
        MobCorpse corpse = eliteCorpse(h);
        CompoundTag saved = corpse.saveWithoutId(new CompoundTag());
        MobCorpse copy = new MobCorpse(Corpses.MOB.get(), h.getLevel());
        copy.load(saved);
        h.assertTrue(copy.saveWithoutId(new CompoundTag()).equals(saved), "read and saved again it is " + copy.saveWithoutId(new CompoundTag()) + ", not " + saved);
        h.assertTrue(copy.mob().equals(corpse.mob()) && ItemStack.matches(copy.search().item(dropped(corpse)), new ItemStack(CorpseTestHooks.DROP)), "it is not what it was");
        h.succeed();
    }
}
