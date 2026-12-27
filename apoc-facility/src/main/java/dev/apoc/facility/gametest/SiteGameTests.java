package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.FacilityMilestones;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityGate;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The {@link Site}s and their keys, on safehouses built as the world generation builds them, off to the side of the
 * tests.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SiteGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "sites";
    private static final ResourceLocation STORAGE = ApocFacility.id("military_storage");
    /** How many rolls make sure: one in 2^41 that a container with a key in three of ten rolls has none. */
    static final int ROLLS = 80;

    private SiteGameTests() {}

    /** A safehouse in the world, and where its things are. */
    private record Built(ServerLevel level, Site site, BlockPos hall, BlockPos vault, BlockPos door) {
        boolean open() {
            SecurityGate gate = SecurityGate.at(level, door);
            return gate != null && gate.isOpen();
        }

        void shut() {
            SecurityGate gate = SecurityGate.at(level, door);
            if (gate != null && gate.isOpen()) gate.close();
        }

        /** Uses its vault's door with {@code key} in hand. */
        boolean opensWith(Player player, ItemStack key) {
            shut();
            player.setItemInHand(InteractionHand.MAIN_HAND, key.copy());
            level.getBlockState(door).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(door), Direction.NORTH, door, false));
            boolean opened = open();
            shut();
            return opened;
        }
    }

    /** Builds the {@code nth} safehouse, well away from the others, as the world generation does, with the chunks remembering it. */
    private static Built build(GameTestHelper h, int nth) {
        ServerLevel level = h.getLevel();
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(
                ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("safehouse")));
        ChunkPos at = new ChunkPos(h.absolutePos(BlockPos.ZERO).offset(400 + 160 * nth, 0, 400));
        for (ChunkPos c : around(at)) {
            level.setChunkForced(c.x, c.z, true);
            level.getChunk(c.x, c.z);
        }
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        StructureStart start = structure.generate(level.registryAccess(), generator, generator.getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), level.getSeed(), at, 0, level, biome -> true);
        BoundingBox box = start.getBoundingBox();
        ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).forEach(c -> {
            start.placeInChunk(level, level.structureManager(), generator, level.getRandom(), new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(),
                    c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxBuildHeight(), c.getMaxBlockZ()), c);
            level.getChunk(c.x, c.z).addReferenceForStructure(structure, at.toLong());
        });
        level.getChunk(at.x, at.z).setStartForStructure(structure, start);

        BlockPos generatorAt = find(h, level, box, FacilityBlocks.SAFEHOUSE_GENERATOR.get());
        Site site = Sites.at(level, generatorAt).orElseThrow(() -> new AssertionError("the safehouse is no site"));
        BlockPos door = null;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(p).getBlock() instanceof SecurityDoorBlock) {
                door = p.immutable();
                break;
            }
        }
        h.assertTrue(door != null, "the safehouse has no locked door");
        return new Built(level, site, find(h, level, box, MilitaryBlocks.RATION_BOX.get()), find(h, level, box, MilitaryBlocks.EQUIPMENT_CRATE.get()), door);
    }

    private static List<ChunkPos> around(ChunkPos at) {
        return ChunkPos.rangeClosed(at, 4).toList();
    }

    private static BlockPos find(GameTestHelper h, ServerLevel level, BoundingBox box, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(p).is(block)) return p.immutable();
        }
        throw new AssertionError("the safehouse has no " + block);
    }

    /** The keys in {@value #ROLLS} chests' worth of loot rolled at {@code at}. */
    static List<ItemStack> keysRolled(ServerLevel level, BlockPos at) {
        LootTable chest = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        List<ItemStack> keys = new ArrayList<>();
        for (int i = 0; i < ROLLS; i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(at)).create(LootContextParamSets.CHEST);
            for (ItemStack stack : chest.getRandomItems(params)) {
                if (stack.has(FacilityItems.ACCESS_CREDENTIAL.get())) keys.add(stack);
            }
        }
        return keys;
    }

    /** Each building has a name of its own, and knows where it ends; its key is for its own door alone. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void everyBuildingHasItsOwnNameAndKey(GameTestHelper h) {
        Built a = build(h, 0), b = build(h, 1);
        for (Built x : List.of(a, b)) h.assertTrue(x.site.name().matches("[A-Z][0-9][A-Z]-[0-9]{2}"), "an odd name: " + x.site.name());
        h.assertTrue(!a.site.name().equals(b.site.name()) && !a.site.id().equals(b.site.id()), "both are called " + a.site.name());
        h.assertTrue(Sites.at(a.level, a.door).map(Site::name).equals(Optional.of(a.site.name())), "its door is not in it, or its name changed");
        BlockPos beside = new BlockPos(a.site.box().minX() - 10, a.hall.getY(), a.hall.getZ());
        h.assertTrue(Sites.at(a.level, beside).isEmpty(), "ten blocks off is in it");
        h.assertTrue(Sites.near(a.level, beside, 32).map(Site::id).equals(Optional.of(a.site.id())), "ten blocks off is not near it");
        h.assertTrue(Sites.near(a.level, beside, 9).isEmpty(), "ten blocks off is within nine");

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack key = SiteKeys.key(a.site, STORAGE);
        h.assertTrue(key.getHoverName().getString().contains(a.site.name()), "the key is called " + key.getHoverName().getString());
        h.assertTrue(a.opensWith(player, key), "its own key does not open it");
        h.assertFalse(b.opensWith(player, key), "another building's key opens it");
        h.assertFalse(a.opensWith(player, SiteKeys.key(a.site, ApocFacility.id("military_armory"))), "the key to another of its rooms opens it");
        ItemStack any = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        h.assertTrue(a.opensWith(player, any) && b.opensWith(player, any), "a key of no building's does not open both");
        h.succeed();
    }

    /** Every sort of building has something players call it: add {@code structure.apoc_facility.<its name>} to the languages. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void everyBuildingIsCalledSomething(GameTestHelper h) {
        for (ResourceLocation id : h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).keySet()) {
            if (!id.getNamespace().equals(ApocFacility.MODID) || id.getPath().startsWith("gametest/")) continue;
            String key = "structure.apoc_facility." + id.getPath().replaceFirst("_(woodland|desert)$", "");
            h.assertTrue(Language.getInstance().has(key), id + " has no name: the languages lack " + key);
        }
        h.succeed();
    }

    /** The firsts a player gets an advancement for: in by the door, with its own key and no other, and the generator. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void firstsAreMilestones(GameTestHelper h) {
        Built a = build(h, 4);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        Sites.look(player);
        h.assertFalse(has(player, FacilityMilestones.SITE), "far from any building they have been in one");
        player.moveTo(Vec3.atBottomCenterOf(a.hall.above()));
        Sites.look(player);
        h.assertTrue(has(player, FacilityMilestones.SITE), "in the building they have not been in one");

        h.assertTrue(a.opensWith(player, new ItemStack(FacilityItems.STOREROOM_KEY.get())) && !has(player, FacilityMilestones.KEY), "a key of no building's is its own");
        // Its last use: the key breaks.
        ItemStack key = SiteKeys.key(a.site, STORAGE);
        key.setDamageValue(key.getMaxDamage() - 1);
        h.assertTrue(a.opensWith(player, key) && has(player, FacilityMilestones.KEY), "its own key does not count");

        BlockPos at = find(h, a.level, a.site.box(), FacilityBlocks.SAFEHOUSE_GENERATOR.get());
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        a.level.getBlockState(at).useWithoutItem(a.level, player, hit);
        h.assertTrue(has(player, FacilityMilestones.SAFEHOUSE) && !has(player, FacilityMilestones.REPAIR), "starting the generator does not count, or counts as a repair");
        SafehouseQuery.get().hit(a.level, at, 1_000_000, null);
        a.level.getBlockState(at).useItemOn(new ItemStack(Items.IRON_INGOT), a.level, player, InteractionHand.MAIN_HAND, hit);
        a.level.getBlockState(at).useItemOn(new ItemStack(Items.IRON_BLOCK), a.level, player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(has(player, FacilityMilestones.REPAIR), "repairing the generator does not count");
        player.server.getPlayerList().remove(player);
        h.succeed();
    }

    private static boolean has(ServerPlayer player, ResourceLocation milestone) {
        return player.getAdvancements().getOrStartProgress(player.server.getAdvancements().get(milestone)).isDone();
    }

    /** Its containers have its keys, but not the one behind the very door; chests elsewhere have none. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void itsContainersHoldItsKeys(GameTestHelper h) {
        Built a = build(h, 2);
        h.assertTrue(SiteKeys.rooms(a.level, a.site).equals(Set.of(STORAGE)), "its rooms are " + SiteKeys.rooms(a.level, a.site));
        h.assertTrue(SiteKeys.roomsFor(a.level, a.site, a.hall).equals(List.of(STORAGE)), "its hall is locked");
        List<ItemStack> keys = keysRolled(a.level, a.hall);
        h.assertTrue(!keys.isEmpty() && keys.size() < ROLLS, keys.size() + " keys in " + ROLLS + " containers");
        for (ItemStack key : keys) h.assertTrue(ItemStack.isSameItemSameComponents(key, SiteKeys.key(a.site, STORAGE)), "not its key: " + key);
        h.assertTrue(keysRolled(a.level, a.vault).isEmpty(), "its vault's key lies in the vault");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, keys.getFirst());
        a.level.getBlockState(a.door).useWithoutItem(a.level, player, new BlockHitResult(Vec3.atCenterOf(a.door), Direction.NORTH, a.door, false));
        h.assertTrue(a.open(), "the key found does not open it");
        h.assertTrue(keysRolled(a.level, a.vault).isEmpty(), "with its door open the vault's key lies in the vault");
        a.shut();
        h.assertTrue(keysRolled(a.level, new BlockPos(a.site.box().minX() - 4, a.hall.getY(), a.hall.getZ())).isEmpty(), "a chest outside has its key");
        h.assertTrue(keysRolled(h.getLevel(), h.absolutePos(BlockPos.ZERO)).isEmpty(), "a chest far off has a key");
        h.succeed();
    }

    /** A container that is locked up has no key at all, not the one to another room either (owner, 2026-12-11). */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void lockedContainersHoldNoKeys(GameTestHelper h) {
        Built a = build(h, 5);
        ResourceLocation armory = ApocFacility.id("military_armory");
        hangKeyDoor(a.level, a.hall.above(2), armory);
        h.assertTrue(SiteKeys.roomsFor(a.level, a.site, a.hall).equals(List.of(armory, STORAGE)), "in its hall are the keys to " + SiteKeys.roomsFor(a.level, a.site, a.hall));
        h.assertTrue(SiteKeys.roomsFor(a.level, a.site, a.vault).isEmpty(), "in its vault are the keys to " + SiteKeys.roomsFor(a.level, a.site, a.vault));
        h.assertTrue(keysRolled(a.level, a.vault).isEmpty(), "a key lies in the vault");
        h.succeed();
    }

    /** Puts the lower half of a door at {@code at} that wants the key to {@code room}; it shuts nothing in. */
    static void hangKeyDoor(ServerLevel level, BlockPos at, ResourceLocation room) {
        level.setBlock(at, FacilityBlocks.ARMORY_GRATE_DOOR.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ((SecurityLockBlockEntity) level.getBlockEntity(at)).setLock(new AccessLock(Optional.empty(), List.of(room), LockMode.KEY_ONLY, 0));
    }

    /** The other mods are told what its vault is locked with, whether its door stands open or not, and that nothing else is. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void otherModsAreToldOfItsLocks(GameTestHelper h) {
        Built a = build(h, 6);
        h.assertTrue(LockQuery.get().locksRound(a.level, a.vault).equals(Set.of(STORAGE)), "its vault is locked with " + LockQuery.get().locksRound(a.level, a.vault));
        h.assertTrue(LockQuery.get().locksRound(a.level, a.hall).isEmpty(), "its hall is locked with " + LockQuery.get().locksRound(a.level, a.hall));
        h.assertTrue(LockQuery.get().locksRound(h.getLevel(), h.absolutePos(BlockPos.ZERO)).isEmpty(), "a place in no building is locked");
        SecurityGate.at(a.level, a.door).open(0, h.makeMockPlayer(GameType.SURVIVAL));
        h.assertTrue(a.open() && LockQuery.get().locksRound(a.level, a.vault).equals(Set.of(STORAGE)), "with its door open its vault is locked with " + LockQuery.get().locksRound(a.level, a.vault));
        h.succeed();
    }

    /** Hostile mobs near it have them, when a player killed them. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void mobsNearItCarryItsKeys(GameTestHelper h) {
        Built a = build(h, 3);
        BlockPos near = new BlockPos(a.site.box().minX() - 20, a.hall.getY(), a.hall.getZ());
        BlockPos far = new BlockPos(a.site.box().minX() - 40, a.hall.getY(), a.hall.getZ());
        List<ItemStack> keys = killed(a.level, near, true);
        int most = (int) (400 * FacilityConfig.keyMobChance() * 2);
        h.assertTrue(!keys.isEmpty() && keys.size() < most, keys.size() + " keys on 400 mobs");
        for (ItemStack key : keys) h.assertTrue(ItemStack.isSameItemSameComponents(key, SiteKeys.key(a.site, STORAGE)), "not its key: " + key);
        h.assertTrue(killed(a.level, near, false).isEmpty(), "a mob no player killed drops its key");
        h.assertTrue(killed(a.level, far, true).isEmpty(), "a mob forty blocks off has its key");
        h.succeed();
    }

    /** The keys 400 zombies drop at {@code at}. */
    private static List<ItemStack> killed(ServerLevel level, BlockPos at, boolean byPlayer) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(Vec3.atBottomCenterOf(at));
        List<ItemStack> keys = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            List<ItemEntity> drops = new ArrayList<>();
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(zombie, level.damageSources().generic(), drops, byPlayer));
            drops.forEach(drop -> keys.add(drop.getItem()));
        }
        return keys;
    }
}
