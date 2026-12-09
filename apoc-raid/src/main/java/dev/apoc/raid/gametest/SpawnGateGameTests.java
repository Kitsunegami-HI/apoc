package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.SpawnOrigin.Kind;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.gate.SpawnGate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The spawn gate: one case per origin, each marked and counted once; mobs read from a save or arriving from another
 * dimension are neither marked nor counted again. Where vanilla's own path needs a player far away or the dark (natural
 * spawning, evoker spells), the test makes the same calls that path makes. Tests that look a mob up in their box use
 * skeletons: a zombie that finalizes as a baby may climb onto a chicken up to 5 blocks away, out of the box.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SpawnGateGameTests {
    private static final String EMPTY = "gametest/empty";

    private SpawnGateGameTests() {}

    /** NaturalSpawner finalizes a mob as natural, then adds it with its passengers. */
    @GameTest(template = EMPTY)
    public static void naturalSpawnIsNatural(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        long before = admitted(Kind.NATURAL, "minecraft");
        Zombie zombie = create(h, EntityType.ZOMBIE);
        EventHooks.finalizeMobSpawn(zombie, level, level.getCurrentDifficultyAt(zombie.blockPosition()), MobSpawnType.NATURAL, null);
        level.addFreshEntityWithPassengers(zombie);
        assertOrigin(h, zombie, Kind.NATURAL, "gate/natural", null);
        h.assertTrue(admitted(Kind.NATURAL, "minecraft") > before, "the natural zombie was not counted");
        // The lib's violation log is for what a guard refuses; letting a mob in is not a violation.
        h.assertTrue(ViolationLog.counts().keySet().stream().noneMatch(id -> id.toString().startsWith(SpawnGate.GUARD.toString())),
                "the gate wrote admissions into the violation log: " + ViolationLog.counts().keySet());
        discard(zombie);
        h.succeed();
    }

    /** A structure template placed with its mobs finalized, as structure pieces are. */
    @GameTest(template = EMPTY)
    public static void structureMobIsStructure(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Skeleton original = h.spawn(EntityType.SKELETON, 1, 0, 1);
        StructureTemplate template = new StructureTemplate();
        BlockPos corner = h.absolutePos(BlockPos.ZERO);
        template.fillFromWorld(level, corner, new Vec3i(3, 3, 3), true, Blocks.STRUCTURE_VOID);
        original.discard();
        template.placeInWorld(level, corner, corner, new StructurePlaceSettings().setFinalizeEntities(true), level.getRandom(), Block.UPDATE_CLIENTS);
        Skeleton placed = only(h, EntityType.SKELETON);
        assertOrigin(h, placed, Kind.STRUCTURE, "gate/structure", null);
        discard(placed);
        h.succeed();
    }

    /** A spawner block's own tick, with a player beside it. */
    @GameTest(template = EMPTY)
    public static void spawnerMobIsSpawner(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos relative = new BlockPos(1, 2, 1);
        h.setBlock(relative, Blocks.SPAWNER);
        SpawnerBlockEntity spawner = h.getBlockEntity(relative);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 0, 1.5));
        spawner.getSpawner().load(level, h.absolutePos(relative), snbt("""
                {Delay: 0s, SpawnCount: 1s, RequiredPlayerRange: 16s, MaxNearbyEntities: 6s, MinSpawnDelay: 200s, MaxSpawnDelay: 400s,
                 SpawnData: {entity: {id: "minecraft:skeleton", Pos: [%sd, %sd, %sd]}, custom_spawn_rules: {}}}"""
                .formatted(at.x, at.y, at.z)));
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        player.moveTo(at.x + 1, at.y, at.z);
        try {
            spawner.getSpawner().serverTick(level, h.absolutePos(relative));
        } finally {
            level.getServer().getPlayerList().remove(player);
            h.setBlock(relative, Blocks.AIR);
        }
        Skeleton skeleton = only(h, EntityType.SKELETON);
        assertOrigin(h, skeleton, Kind.SPAWNER, "gate/spawner", null);
        discard(skeleton);
        h.succeed();
    }

    /** The director marks what it spawns before adding it; the gate keeps that mark and counts it under the director. */
    @GameTest(template = EMPTY)
    public static void directorMarkIsKept(GameTestHelper h) {
        long before = admitted(Kind.DIRECTOR, "minecraft");
        Zombie zombie = create(h, EntityType.ZOMBIE);
        SpawnOrigin.mark(zombie, SpawnOrigin.of(Kind.DIRECTOR, ApocRaid.id("director")));
        h.getLevel().addFreshEntity(zombie);
        assertOrigin(h, zombie, Kind.DIRECTOR, "director", null);
        h.assertTrue(admitted(Kind.DIRECTOR, "minecraft") == before + 1, "the director's zombie was not counted once");
        discard(zombie);
        h.succeed();
    }

    /** A slime that dies splits into smaller ones, each from it. */
    @GameTest(template = EMPTY)
    public static void splitSlimesAreSummonedFromTheirParent(GameTestHelper h) {
        Slime slime = h.spawn(EntityType.SLIME, 1, 0, 1);
        slime.setSize(2, true);
        slime.setHealth(0);
        slime.remove(Entity.RemovalReason.KILLED);
        List<Slime> children = inBox(h, EntityType.SLIME).stream().filter(s -> s != slime).toList();
        h.assertTrue(children.size() >= 2, "expected at least two small slimes, found " + children.size());
        for (Slime child : children) assertOrigin(h, child, Kind.SUMMONED, "gate/split", slime.getUUID());
        children.forEach(SpawnGateGameTests::discard);
        h.succeed();
    }

    /** The evoker's spell finalizes a vex as summoned and then sets its owner; the owner becomes the parent. */
    @GameTest(template = EMPTY)
    public static void summonedVexIsFromItsSummoner(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Evoker evoker = h.spawn(EntityType.EVOKER, 0, 0, 0);
        Vex vex = create(h, EntityType.VEX);
        EventHooks.finalizeMobSpawn(vex, level, level.getCurrentDifficultyAt(vex.blockPosition()), MobSpawnType.MOB_SUMMONED, null);
        vex.setOwner(evoker);
        level.addFreshEntityWithPassengers(vex);
        assertOrigin(h, vex, Kind.SUMMONED, "gate/mob_summoned", evoker.getUUID());
        discard(vex);
        discard(evoker);
        h.succeed();
    }

    /** Lightning turns a pig into a zombified piglin; the conversion is announced before the new mob joins. */
    @GameTest(template = EMPTY)
    public static void lightningConversionIsFromThePig(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Pig pig = h.spawn(EntityType.PIG, 1, 0, 1);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        pig.thunderHit(level, bolt);
        ZombifiedPiglin piglin = only(h, EntityType.ZOMBIFIED_PIGLIN);
        assertOrigin(h, piglin, Kind.CONVERTED, "gate/conversion", pig.getUUID());
        discard(piglin);
        h.succeed();
    }

    /** A zombie turning into a drowned joins first and is announced after. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void drownedConversionIsFromTheZombie(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Zombie zombie = create(h, EntityType.ZOMBIE);
        // Far from every player a plain zombie despawns on its first tick, before it could convert.
        zombie.setPersistenceRequired();
        CompoundTag saved = zombie.saveWithoutId(new CompoundTag());
        saved.putInt("DrownedConversionTime", 1);
        zombie.load(saved);
        level.addFreshEntity(zombie);
        UUID from = zombie.getUUID();
        h.succeedWhen(() -> {
            List<Drowned> drowned = inBox(h, EntityType.DROWNED);
            h.assertTrue(drowned.size() == 1, "expected one drowned, found " + drowned.size());
            assertOrigin(h, drowned.get(0), Kind.CONVERTED, "gate/conversion", from);
            discard(drowned.get(0));
        });
    }

    /** An iron golem built with a carved pumpkin is the player's side. */
    @GameTest(template = EMPTY)
    public static void builtGolemIsThePlayers(GameTestHelper h) {
        h.setBlock(1, 0, 1, Blocks.IRON_BLOCK);
        h.setBlock(0, 1, 1, Blocks.IRON_BLOCK);
        h.setBlock(1, 1, 1, Blocks.IRON_BLOCK);
        h.setBlock(2, 1, 1, Blocks.IRON_BLOCK);
        h.setBlock(1, 2, 1, Blocks.CARVED_PUMPKIN);
        IronGolem golem = only(h, EntityType.IRON_GOLEM);
        assertOrigin(h, golem, Kind.PLAYER, "gate/player_built", null);
        discard(golem);
        h.succeed();
    }

    /** A mob that comes in with an owner (a pet, a familiar, a maid) is its owner's. */
    @GameTest(template = EMPTY)
    public static void ownedMobIsItsOwners(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        Wolf wolf = create(h, EntityType.WOLF);
        wolf.setOwnerUUID(owner);
        h.getLevel().addFreshEntity(wolf);
        assertOrigin(h, wolf, Kind.PLAYER, "gate/owner", owner);
        discard(wolf);
        h.succeed();
    }

    /**
     * /summon finalizes its mob as a command spawn. Given NBT it does not finalize, so the mob comes in unmarked; it is
     * still counted, as unknown.
     */
    @GameTest(template = EMPTY)
    public static void summonedByCommand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Vec3 at = h.absoluteVec(new Vec3(1.5, 0, 1.5));
        var source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(at).withPermission(4).withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(source, "summon minecraft:skeleton ~ ~ ~");
        Skeleton skeleton = only(h, EntityType.SKELETON);
        assertOrigin(h, skeleton, Kind.COMMAND, "gate/command", null);
        discard(skeleton);

        long unknownBefore = admitted(Kind.UNKNOWN, "minecraft");
        level.getServer().getCommands().performPrefixedCommand(source, "summon minecraft:husk ~ ~ ~ {NoAI: 1b}");
        Mob husk = only(h, EntityType.HUSK);
        h.assertFalse(SpawnOrigin.marked(husk), "a husk summoned with NBT is marked: " + SpawnOrigin.get(husk));
        h.assertTrue(admitted(Kind.UNKNOWN, "minecraft") > unknownBefore, "the unmarked husk was not counted as unknown");
        discard(husk);
        h.succeed();
    }

    /** Animals bred by a player are the player's; bred otherwise, they come from a parent. */
    @GameTest(template = EMPTY)
    public static void bredByAPlayerIsThePlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Cow mother = h.spawn(EntityType.COW, 0, 0, 1);
        Cow father = h.spawn(EntityType.COW, 2, 0, 1);
        try {
            mother.setInLove(player);
            father.setInLove(player);
            mother.spawnChildFromBreeding(level, father);
            Cow calf = only(h, EntityType.COW, AgeableMob::isBaby);
            assertOrigin(h, calf, Kind.PLAYER, "gate/breeding", player.getUUID());
            discard(calf);

            // A pair no player fed (vanilla keeps who fed an animal after its love runs out, so fresh cows).
            Cow wildMother = h.spawn(EntityType.COW, 0, 0, 2);
            Cow wildFather = h.spawn(EntityType.COW, 2, 0, 2);
            wildMother.spawnChildFromBreeding(level, wildFather);
            Cow wildCalf = only(h, EntityType.COW, AgeableMob::isBaby);
            assertOrigin(h, wildCalf, Kind.SUMMONED, "gate/breeding", wildMother.getUUID());
            List.of(wildCalf, wildMother, wildFather).forEach(SpawnGateGameTests::discard);
        } finally {
            level.getServer().getPlayerList().remove(player);
            discard(mother);
            discard(father);
        }
        h.succeed();
    }

    /** A spawn egg used on the ground counts as a command. */
    @GameTest(template = EMPTY)
    public static void spawnEggIsACommand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        try {
            ItemStack egg = new ItemStack(Items.SKELETON_SPAWN_EGG);
            player.setItemInHand(InteractionHand.MAIN_HAND, egg);
            BlockPos floor = h.absolutePos(new BlockPos(1, -1, 1));
            egg.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        Skeleton skeleton = only(h, EntityType.SKELETON);
        assertOrigin(h, skeleton, Kind.COMMAND, "gate/spawn_egg", null);
        discard(skeleton);
        h.succeed();
    }

    /** A fish let out of a bucket is the player's. */
    @GameTest(template = EMPTY)
    public static void bucketedFishIsThePlayers(GameTestHelper h) {
        ((MobBucketItem) Items.COD_BUCKET).checkExtraContent(null, h.getLevel(), new ItemStack(Items.COD_BUCKET), h.absolutePos(new BlockPos(1, 0, 1)));
        Cod cod = only(h, EntityType.COD);
        assertOrigin(h, cod, Kind.PLAYER, "gate/bucket", null);
        discard(cod);
        h.succeed();
    }

    /**
     * A dispenser firing a spawn egg counts as a command. (A player stands by: the dispenser fires a few ticks later,
     * and a monster with no player within 128 blocks despawns on its first tick.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void dispensedEggIsACommand(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 by = h.absoluteVec(new Vec3(2.5, 0, 2.5));
        player.moveTo(by.x, by.y, by.z);
        BlockPos dispenser = new BlockPos(0, 1, 1);
        h.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        DispenserBlockEntity contents = h.getBlockEntity(dispenser);
        contents.setItem(0, new ItemStack(Items.SKELETON_SPAWN_EGG));
        h.setBlock(new BlockPos(0, 2, 1), Blocks.REDSTONE_BLOCK);
        h.succeedWhen(() -> {
            Skeleton skeleton = only(h, EntityType.SKELETON);
            assertOrigin(h, skeleton, Kind.COMMAND, "gate/dispenser", null);
            discard(skeleton);
            h.getLevel().getServer().getPlayerList().remove(player);
        });
    }

    /**
     * A mob that joins again as itself (a mount saved with its player, a parrot hopping off a shoulder) keeps its mark
     * and is not counted again: the gate counts each mob once in its life.
     */
    @GameTest(template = EMPTY)
    public static void mobJoiningAgainIsNotCountedAgain(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Skeleton first = create(h, EntityType.SKELETON);
        EventHooks.finalizeMobSpawn(first, level, level.getCurrentDifficultyAt(first.blockPosition()), MobSpawnType.COMMAND, null);
        level.addFreshEntity(first);
        h.assertTrue(SpawnGate.counted(first), "the gate did not note that it counted the skeleton");
        CompoundTag saved = new CompoundTag();
        first.save(saved);
        first.discard();

        long before = admitted(Kind.COMMAND, "minecraft");
        Entity again = EntityType.loadEntityRecursive(saved, level, e -> e);
        // What the player list does with a mount saved in the player's data.
        h.assertTrue(again != null && level.addWithUUID(again), "the saved skeleton could not join again");
        assertOrigin(h, again, Kind.COMMAND, "gate/command", null);
        h.assertTrue(admitted(Kind.COMMAND, "minecraft") == before, "the skeleton was counted again as it joined again");
        discard(again);
        h.succeed();
    }

    /**
     * Mobs read from a save keep their mark, or stay unmarked, and are not counted again. (The marked one is a command
     * mob: natural counts also grow as the test world generates, off the server thread.)
     */
    @GameTest(template = EMPTY)
    public static void loadedMobsAreLeftAlone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Zombie marked = create(h, EntityType.ZOMBIE);
        SpawnOrigin origin = SpawnOrigin.of(Kind.COMMAND, ApocRaid.id("gametest"));
        SpawnOrigin.mark(marked, origin);
        Zombie unmarked = create(h, EntityType.ZOMBIE);
        CompoundTag markedSave = marked.saveWithoutId(new CompoundTag());
        CompoundTag unmarkedSave = unmarked.saveWithoutId(new CompoundTag());

        long command = admitted(Kind.COMMAND, "minecraft");
        long unknown = admitted(Kind.UNKNOWN, "minecraft");
        Zombie markedCopy = EntityType.ZOMBIE.create(level);
        markedCopy.load(markedSave);
        Zombie unmarkedCopy = EntityType.ZOMBIE.create(level);
        unmarkedCopy.load(unmarkedSave);
        // Added as loaded from disk, as a chunk read from the save adds its entities.
        level.addLegacyChunkEntities(Stream.of(markedCopy, unmarkedCopy));

        h.assertTrue(SpawnOrigin.get(markedCopy).equals(origin), "a loaded mob's mark changed: " + SpawnOrigin.get(markedCopy));
        h.assertFalse(SpawnOrigin.marked(unmarkedCopy), "an unmarked mob was marked as it loaded: " + SpawnOrigin.get(unmarkedCopy));
        h.assertTrue(admitted(Kind.COMMAND, "minecraft") == command, "a loaded zombie was counted again");
        h.assertTrue(admitted(Kind.UNKNOWN, "minecraft") == unknown, "a loaded unmarked zombie was counted");
        discard(markedCopy);
        discard(unmarkedCopy);
        h.succeed();
    }

    /**
     * Mobs placed as the world generates are marked when they are finalized and saved into the new chunk; once the chunk
     * is done they join the level (not as loaded from disk) and are counted then, once, keeping their mark.
     */
    @GameTest(template = EMPTY)
    public static void worldGeneratedMobIsCountedAsItJoins(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Zombie generated = create(h, EntityType.ZOMBIE);
        SpawnOrigin origin = SpawnOrigin.of(Kind.STRUCTURE, ApocRaid.id("gate/structure"));
        SpawnOrigin.mark(generated, origin);
        CompoundTag saved = new CompoundTag();
        generated.save(saved);
        long before = admitted(Kind.STRUCTURE, "minecraft");
        // What a finished chunk does with the mobs its structures placed.
        level.addWorldGenChunkEntities(EntityType.loadEntitiesRecursive(List.of(saved), level));
        Zombie joined = only(h, EntityType.ZOMBIE);
        h.assertTrue(SpawnOrigin.get(joined).equals(origin), "the generated zombie's mark changed: " + SpawnOrigin.get(joined));
        h.assertTrue(admitted(Kind.STRUCTURE, "minecraft") == before + 1, "the generated zombie was not counted once");
        discard(joined);
        h.succeed();
    }

    /** A mob changing dimension arrives as a copy; it keeps its mark and is not counted again. */
    @GameTest(template = EMPTY)
    public static void dimensionChangeIsNotCountedAgain(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "the test server has no nether");
        Zombie zombie = create(h, EntityType.ZOMBIE);
        SpawnOrigin origin = SpawnOrigin.of(Kind.SPAWNER, ApocRaid.id("gametest"));
        SpawnOrigin.mark(zombie, origin);
        h.getLevel().addFreshEntity(zombie);

        long spawner = admitted(Kind.SPAWNER, "minecraft");
        nether.getChunk(0, 0);
        Entity arrived = zombie.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 64, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
        h.assertTrue(arrived != null && arrived != zombie && arrived.level() == nether, "the zombie did not arrive in the nether");
        h.assertTrue(SpawnOrigin.get(arrived).equals(origin), "the mark did not come along: " + SpawnOrigin.get(arrived));
        h.assertTrue(admitted(Kind.SPAWNER, "minecraft") == spawner, "the zombie was counted again in the nether");
        arrived.discard();
        h.succeed();
    }

    static <T extends Mob> T create(GameTestHelper h, EntityType<T> type) {
        T mob = type.create(h.getLevel());
        if (mob == null) throw new IllegalStateException("could not create " + type);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 0, 1.5));
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        return mob;
    }

    static <T extends Entity> T only(GameTestHelper h, EntityType<T> type) {
        return only(h, type, e -> true);
    }

    static <T extends Entity> T only(GameTestHelper h, EntityType<T> type, Predicate<? super T> which) {
        List<T> found = inBox(h, type).stream().filter(which).toList();
        h.assertTrue(found.size() == 1, "expected one " + BuiltInRegistries.ENTITY_TYPE.getKey(type) + ", found " + found.size());
        return found.get(0);
    }

    /**
     * The live entities of a type in the test's box. The box ({@code getBounds}) starts at relative y = 1; the layer
     * below, y = 0, is the air just above the floor where these tests put their mobs, so it is included.
     */
    static <T extends Entity> List<T> inBox(GameTestHelper h, EntityType<T> type) {
        return h.getLevel().getEntities(type, h.getBounds().expandTowards(0, -1, 0), Entity::isAlive);
    }

    static void assertOrigin(GameTestHelper h, Entity entity, Kind kind, @Nullable String causePath, @Nullable UUID parent) {
        SpawnOrigin origin = SpawnOrigin.get(entity);
        String what = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + " is marked " + origin;
        h.assertTrue(origin.kind() == kind, what + ", expected " + kind.getSerializedName());
        if (causePath != null) {
            h.assertTrue(origin.cause().equals(Optional.of(ApocRaid.id(causePath))), what + ", expected the cause apoc_raid:" + causePath);
        }
        if (parent != null) h.assertTrue(origin.parent().equals(Optional.of(parent)), what + ", expected it from " + parent);
    }

    static long admitted(Kind kind, String mod) {
        return SpawnGate.admitted().get(kind, mod);
    }

    /** Removes a mob and whatever it rides or carries (a natural zombie may come as a chicken jockey). */
    static void discard(Entity entity) {
        entity.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard);
    }

    private static CompoundTag snbt(String text) {
        try {
            return TagParser.parseTag(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("bad SNBT in a test: " + text, e);
        }
    }
}
