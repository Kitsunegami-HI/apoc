package dev.apoc.facility.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.gametest.IcebreakerGameTests.Ship;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.radiation.RadiationSources;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.RadiationQuery;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The icebreaker's house (tools/structures/icebreaker_house.py, whose numbers these are): the radiator that is warm, the locker with the counter, who is in the ward, who
 * holds her, and what her boxes are worth. That one can get at all of it, and that what is to be counted is as many as it should be, the script checks.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class IcebreakerHouseGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos RADIATOR = new BlockPos(2, 1, 2);
    private static final String LOOT = "apoc_raid:loot", OCCUPATION = "apoc_facility:icebreaker";
    /** The piece all of the house is in, and the one before it: where their corners are in her own numbers. */
    private static final Map<String, BlockPos> TILES = Map.of("tile_1_0_1", new BlockPos(32, -11, -17), "tile_0_0_1", new BlockPos(-12, -11, -17));

    private IcebreakerHouseGameTests() {}

    // ---------------------------------------------------------------------------------------------------------------- the radiator

    private static float warmth(GameTestHelper h, Pig pig, double x) {
        Vec3 at = h.absoluteVec(new Vec3(RADIATOR.getX() + 0.5 + x, RADIATOR.getY(), RADIATOR.getZ() + 0.5));
        pig.moveTo(at);
        return NeoForge.EVENT_BUS.post(new ClimateEvent(pig, pig.blockPosition())).terms().stream().filter(t -> t.id().equals(RadiationSources.RADIATOR)).map(ClimateEvent.Term::celsius).findFirst().orElse(0f);
    }

    private static double dose(GameTestHelper h, double x) {
        return RadiationQuery.get().at(h.getLevel(), Vec3.atCenterOf(h.absolutePos(RADIATOR)).add(x, 0, 0));
    }

    private static void turn(GameTestHelper h, Player player, BlockPos at) {
        h.getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(at)), Direction.NORTH, h.absolutePos(at), false));
    }

    /** With what is hot in its pipes a radiator warms and gives its dose near it while it is on, and neither when it is off; opening it is heard. Any other stays cold. */
    @GameTest(template = EMPTY, batch = "icebreaker_radiator")
    public static void oneRadiatorIsWarmAndNotOnlyThat(GameTestHelper h) {
        BlockPos other = RADIATOR.south(3);
        for (BlockPos at : List.of(RADIATOR, other)) {
            h.setBlock(at.north(), Blocks.STONE);
            h.setBlock(at, SeaBlocks.RADIATOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        }
        h.setBlock(RADIATOR.above(), FacilityBlocks.RADIATION_SOURCE.get().defaultBlockState());
        CompoundTag data = new CompoundTag();
        data.putDouble("radius", 5);
        data.putDouble("strength", 0.8);
        data.putBoolean("radiator", true);
        h.getBlockEntity(RADIATOR.above()).loadCustomOnly(data, h.getLevel().registryAccess());
        h.assertTrue(((RadiationSourceBlockEntity) h.getBlockEntity(RADIATOR.above())).saveCustomOnly(h.getLevel().registryAccess()).getBoolean("radiator"), "it forgets that it is a radiator's");
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, RADIATOR.east());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        List<NoiseEvent> heard = new ArrayList<>();
        Consumer<NoiseEvent> ear = noise -> {
            if (noise.kind().equals(ApocFacility.id("radiator")) && noise.level() == h.getLevel()) heard.add(noise);
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, ear);
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(dose(h, 0) == 0 && warmth(h, pig, 1) == 0, "shut it gives " + dose(h, 0) + " a second and " + warmth(h, pig, 1) + " degrees");
                turn(h, player, other);
                h.assertTrue(h.getBlockState(other).getValue(PowerState.STATE) == PowerState.ON && heard.isEmpty() && warmth(h, pig, 1) == 0, "one that nothing comes to does something");
                turn(h, player, RADIATOR);
                h.assertTrue(heard.size() == 1 && heard.getFirst().loudness() == 16 && heard.getFirst().source() == player, "opened it makes " + heard.size() + " noises");
                h.assertTrue(warmth(h, pig, 1) == 24 && warmth(h, pig, 3) > 8 && warmth(h, pig, 3) < 20 && warmth(h, pig, 5) == 0, "it warms by " + warmth(h, pig, 1) + ", " + warmth(h, pig, 3) + ", " + warmth(h, pig, 5));
                h.assertTrue(Math.abs(dose(h, 0) - 0.8) < 1e-6 && Math.abs(dose(h, 2.5) - 0.44) < 1e-6 && dose(h, 5.01) == 0, "its dose is " + dose(h, 0) + ", " + dose(h, 2.5) + ", " + dose(h, 5.01));
                turn(h, player, RADIATOR);
                h.assertTrue(dose(h, 0) == 0 && warmth(h, pig, 1) == 0, "shut again it still gives");
                h.assertTrue(RadiationQuery.get().most(h.getLevel(), Vec3.atCenterOf(h.absolutePos(RADIATOR))) > 0.7, "shut, nobody knows it could");
                turn(h, player, RADIATOR);
                h.setBlock(RADIATOR, Blocks.AIR);
                h.assertTrue(dose(h, 0) == 0 && warmth(h, pig, 1) == 0, "it gives with no radiator there");
            } finally {
                NeoForge.EVENT_BUS.unregister(ear);
                h.setBlock(RADIATOR.above(), Blocks.AIR);
            }
            h.succeed();
        });
    }

    /** Aboard it is the one on the bridge by the bedding, on as she is found, and no other is on; at the wheel, in the wings and in the chart room there is nothing of it. */
    @GameTest(template = EMPTY, batch = "icebreaker_warm", timeoutTicks = 2000)
    public static void warmOnlyByTheBedding(GameTestHelper h) {
        aboard(h, ship -> {
            int radiators = 0;
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(38, 9, -14), new BlockPos(76, 33, 14))) {
                BlockState there = ship.state(p.getX(), p.getY(), p.getZ());
                if (!there.is(SeaBlocks.RADIATOR)) continue;
                radiators++;
                h.assertTrue((there.getValue(PowerState.STATE) == PowerState.ON) == p.equals(new BlockPos(40, 29, 5)), "the radiator at " + p.toShortString() + " is " + there.getValue(PowerState.STATE));
            }
            h.assertTrue(radiators > 20, "there are only " + radiators + " radiators");
            double bed = ship.dose(41, 29, 6), wheel = ship.dose(43, 29, -1), stair = ship.dose(53, 29, 4), wing = ship.dose(42, 29, 12), below = ship.dose(42, 25, -6);
            h.assertTrue(bed > 0.3 && bed < 0.8 && wheel == 0 && stair == 0 && wing == 0 && below == 0, "the dose is " + bed + " in the bedding, " + wheel + " at the wheel, " + stair + ", " + wing + ", " + below);
            h.assertTrue(ship.state(41, 29, 7).is(WildBlocks.LEFT_BEHIND), "by the bedding there is " + ship.state(41, 29, 7)); // the seventh bowl
        });
    }

    /** Once she is there and her sources are listed, which is a tick after they load. */
    private static void aboard(GameTestHelper h, Consumer<Ship> test) {
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ship.ticks() && ship.most(94, -5, 5) > 20, "her chunks do not tick yet"))
                .thenExecuteAfter(2, () -> {
                    try {
                        test.accept(ship);
                    } finally {
                        ship.load(false);
                    }
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------------------------- what the other mods read

    private static JsonObject json(GameTestHelper h, String path) {
        try (InputStream in = h.getLevel().getServer().getResourceManager().open(ApocFacility.id(path))) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new AssertionError(path, e);
        }
    }

    /** What another mod's block stands for: where in her own numbers, which, and its data. */
    private record Swap(BlockPos at, JsonObject state, JsonObject nbt) {
        String name() {
            return state.get("Name").getAsString();
        }

        String says(String key) {
            return nbt.has(key) ? nbt.get(key).getAsString() : "";
        }
    }

    private static List<Swap> swaps(GameTestHelper h) {
        List<Swap> all = new ArrayList<>();
        TILES.forEach((tile, corner) -> json(h, "worldgen/processor_list/icebreaker/" + tile + ".json").getAsJsonArray("processors").forEach(processor -> {
            if (!processor.getAsJsonObject().has("blocks")) return;
            processor.getAsJsonObject().getAsJsonArray("blocks").forEach(one -> {
                JsonObject swap = one.getAsJsonObject();
                var at = swap.getAsJsonArray("at");
                all.add(new Swap(corner.offset(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt()), swap.getAsJsonObject("state"), swap.has("nbt") ? swap.getAsJsonObject("nbt") : new JsonObject()));
            });
        }));
        return all;
    }

    /**
     * Four stand in the ward, one beside each bed, and always: one each, wherever nothing else holds her. One epoch in three it is bandits, eight of them, forward of the waist
     * and none where a dose ever reaches him. All of them go by the one occupation, and stand on what bears them.
     */
    @GameTest(template = EMPTY, batch = "icebreaker_who", timeoutTicks = 2000)
    public static void whoIsInHerForward(GameTestHelper h) {
        List<Swap> markers = swaps(h).stream().filter(s -> s.name().equals("apoc_raid:spawn_marker")).toList();
        List<Swap> ward = markers.stream().filter(s -> s.at.getY() == 13 && s.at.getX() >= 51 && s.at.getX() <= 62 && s.at.getZ() <= -6).toList();
        h.assertTrue(ward.size() == 4 && ward.stream().allMatch(s -> s.at.getZ() == -12 && s.says("count").equals("1") && s.says("radius").equals("1") && s.says("chance").isEmpty() && s.says("side").equals("infected")),
                "in the ward there are " + ward);
        List<Swap> bandits = markers.stream().filter(s -> s.says("side").equals("bandits")).toList();
        h.assertTrue(bandits.size() == 8 && bandits.stream().allMatch(s -> s.says("count").equals("1") && s.says("pool").equals("apoc_mobs:bandits/strongpoint") && s.says("chance").isEmpty()), "of bandits there are " + bandits);
        h.assertTrue(markers.stream().allMatch(s -> s.says("occupation").equals(OCCUPATION) && s.at.getX() < 78), "one of " + markers + " goes by something else, or is aft");
        JsonObject sides = json(h, "apoc_raid/occupation/icebreaker.json").getAsJsonObject("sides");
        h.assertTrue(sides.size() == 2 && sides.get("infected").getAsInt() == 2 * sides.get("bandits").getAsInt(), "the sides are " + sides);
        aboard(h, ship -> {
            for (Swap s : ward) h.assertTrue(ship.state(s.at.getX() - 1, 13, -12).is(MedicalBlocks.HOSPITAL_WARD_BED_HEAD), "no bed beside " + s.at.toShortString());
            for (Swap s : markers) {
                BlockPos at = s.at;
                h.assertTrue(ship.state(at.getX(), at.getY(), at.getZ()).isAir() && ship.state(at.getX(), at.getY() + 1, at.getZ()).isAir(), "there is no room at " + at.toShortString());
                h.assertTrue(ship.state(at.getX(), at.getY() - 1, at.getZ()).isFaceSturdy(ship.level(), ship.at(at.getX(), at.getY() - 1, at.getZ()), Direction.UP), "nothing to stand on at " + at.toShortString());
                h.assertTrue(ship.most(at.getX(), at.getY(), at.getZ()) == 0, "a dose reaches " + at.toShortString());
            }
        });
    }

    /** One locker in the changing room is raid's own, of a kind that always holds a counter, and that is switched on; without raid it is a locker like the others. */
    @GameTest(template = EMPTY, batch = "icebreaker_counter", timeoutTicks = 2000)
    public static void aCounterWasLeftOn(GameTestHelper h) {
        List<Swap> own = swaps(h).stream().filter(s -> s.name().equals("apoc_raid:loot_container")).toList();
        h.assertTrue(own.size() == 1 && own.getFirst().at.equals(new BlockPos(50, 9, -3)) && own.getFirst().says("type").equals("apoc_facility:counter_locker"), "raid's own containers are " + own);
        JsonObject kind = json(h, "apoc_raid/container_type/counter_locker.json");
        h.assertTrue(kind.get("loot_table").getAsString().equals("apoc_facility:container/counter_locker"), "the locker holds " + kind);
        JsonObject pool = json(h, "loot_table/container/counter_locker.json").getAsJsonArray("pools").get(0).getAsJsonObject(), entry = pool.getAsJsonArray("entries").get(0).getAsJsonObject();
        h.assertTrue(pool.get("rolls").getAsInt() == 1 && !pool.has("conditions") && pool.getAsJsonArray("entries").size() == 1 && entry.get("name").getAsString().equals("apoc_medical:geiger_counter")
                && entry.getAsJsonArray("functions").get(0).getAsJsonObject().getAsJsonObject("components").get("apoc_medical:geiger_on").getAsBoolean(), "it always holds " + pool);
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        try {
            h.assertTrue(KeycardGameTests.isContainer(ship.state(50, 9, -3)), "without raid it is " + ship.state(50, 9, -3));
        } finally {
            ship.load(false);
        }
        h.succeed();
    }

    /** What her boxes are marked with, by how high up they stand: 10 to 20 where it is open, 20 on the frozen storey, and in the captain's cabin four of 40 behind her own key, a safe among them. */
    @GameTest(template = EMPTY, batch = "icebreaker_worth")
    public static void whatItIsWorth(GameTestHelper h) {
        Map<Integer, Integer> boxes = new HashMap<>();
        int safes = 0;
        for (Map.Entry<BlockPos, CompoundTag> box : marked(h).entrySet()) {
            BlockPos at = box.getKey();
            CompoundTag marks = box.getValue();
            if (at.getY() < 9 || at.getY() > 33 || at.getX() < 38) continue;
            int base = marks.getInt("base"), feet = 9 + (at.getY() - 9) / 4 * 4;
            boxes.merge(feet, 1, Integer::sum);
            boolean cabin = at.getX() >= 42 && at.getX() <= 48 && at.getZ() >= -8 && at.getZ() <= -4 && feet == 25;
            h.assertTrue(marks.getString("lock").equals(cabin ? "apoc_facility:ship_stores" : ""), "the box at " + at.toShortString() + " is behind " + marks);
            h.assertTrue(cabin ? base == 40 : feet == 17 ? base == 20 : base >= 10 && base <= 20, "the box at " + at.toShortString() + " is marked " + marks);
            if (cabin && box.getValue().getString("block").equals("apoc_facility:commercial_safe")) safes++;
        }
        h.assertTrue(boxes.equals(Map.of(9, 7, 13, 8, 17, 6, 21, 4, 25, 6, 29, 2)) && safes == 1, "by storeys there are " + boxes + ", and " + safes + " safes");
        h.succeed();
    }

    /** The marked containers of the house's piece as it is written: here nobody reads the marks. */
    private static Map<BlockPos, CompoundTag> marked(GameTestHelper h) {
        CompoundTag tile;
        try (InputStream in = h.getLevel().getServer().getResourceManager().open(ApocFacility.id("structure/icebreaker/tile_1_0_1.nbt"))) {
            tile = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        Map<BlockPos, CompoundTag> all = new HashMap<>();
        ListTag blocks = tile.getList("blocks", Tag.TAG_COMPOUND), palette = tile.getList("palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i), marks = block.getCompound("nbt").getCompound("components").getCompound(LOOT);
            if (marks.isEmpty()) continue;
            ListTag at = block.getList("pos", Tag.TAG_INT);
            marks.putString("block", palette.getCompound(block.getInt("state")).getString("Name"));
            all.put(TILES.get("tile_1_0_1").offset(at.getInt(0), at.getInt(1), at.getInt(2)), marks);
        }
        return all;
    }
}
