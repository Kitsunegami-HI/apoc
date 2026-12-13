package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.scan.Scan;
import dev.apoc.medical.temperature.Temperature;
import dev.apoc.medical.temperature.ThermometerItem;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Body temperature (M3b): what is felt, how the core follows it, hypothermia, and the thermometer. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class TemperatureGameTests {
    private static final String EMPTY = "gametest/empty";
    /** A player with this tag feels twenty degrees colder, as another mod would add it ({@link ClimateEvent}). */
    private static final String CHILLED = "apoc_medical_test_chilled";
    private static final float CLOSE = 1e-3f;

    @SubscribeEvent
    static void climate(ClimateEvent event) {
        if (event.entity().getTags().contains(CHILLED)) event.add(ApocMedical.id("gametest/chill"), -20);
    }

    /**
     * Where the player is, as the biome says; what they wear; what is near; what other mods add. A batch of its own: the
     * heat sources stand outside the test's three blocks, and the biome is changed around it.
     */
    @GameTest(template = EMPTY, batch = "temperature_felt")
    public static void whatIsFelt(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        biome(h, player, Biomes.PLAINS);
        Temperature.Felt felt = Temperature.felt(player, body);
        near(h, felt.place(), 18, "the plains");
        h.assertTrue(felt.clothing() == 0 && felt.heat() == 0 && felt.food() == 0 && felt.climate() == 0 && felt.wet() == 0, "felt " + felt);
        biome(h, player, Biomes.SNOWY_PLAINS);
        near(h, Temperature.felt(player, body).place(), -6, "the snowy plains");

        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        near(h, Temperature.felt(player, body).clothing(), 7, "a leather tunic and an iron helmet");
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        near(h, Temperature.felt(player, body).clothing(), 10, "and leather boots");

        BlockPos next = player.blockPosition().east();
        h.getLevel().setBlockAndUpdate(next, Blocks.CAMPFIRE.defaultBlockState());
        near(h, Temperature.felt(player, body).heat(), 30, "a campfire alongside");
        h.getLevel().setBlockAndUpdate(next, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        near(h, Temperature.felt(player, body).heat(), 0, "a campfire put out");
        h.getLevel().setBlockAndUpdate(next, Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().east(3), Blocks.CAMPFIRE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().west(), Blocks.MAGMA_BLOCK.defaultBlockState());
        near(h, Temperature.felt(player, body).heat(), 12, "a campfire three blocks off, and magma alongside");
        h.getLevel().setBlockAndUpdate(player.blockPosition().east(3), Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().east(4), Blocks.CAMPFIRE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().west(), Blocks.AIR.defaultBlockState());
        near(h, Temperature.felt(player, body).heat(), 0, "a campfire four blocks off");
        h.getLevel().setBlockAndUpdate(player.blockPosition().east(4), Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().east(3), Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(player.blockPosition().west(), Blocks.AIR.defaultBlockState());

        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, new ItemStack(Items.MUSHROOM_STEW), 0, ItemStack.EMPTY));
        near(h, Temperature.felt(player, body).food(), 10, "a hot stew");
        h.assertTrue(body.warmFoodTicks() == 20 * 180, "warm for " + body.warmFoodTicks());
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, new ItemStack(Items.BREAD), 0, ItemStack.EMPTY));
        body.setWarmFoodTicks(0);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, new ItemStack(Items.BREAD), 0, ItemStack.EMPTY));
        near(h, Temperature.felt(player, body).food(), 0, "bread");

        player.addTag(CHILLED);
        near(h, Temperature.felt(player, body).climate(), -20, "another mod's cold");
        player.removeTag(CHILLED);
        leave(player);
        h.succeed();
    }

    /** In water: colder, and clothes warm half as much; wet for two minutes after. */
    @GameTest(template = EMPTY)
    public static void wet(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        h.setBlock(1, 1, 1, Blocks.WATER);
        player.doTick();
        h.assertTrue(player.isInWater(), "not in the water");
        Temperature.touched(player, body);
        h.assertTrue(body.wetTicks() == 20 * 120, "a tick in the water, wet for " + body.wetTicks());
        Temperature.Felt felt = Temperature.felt(player, body);
        near(h, felt.wet(), -10, "in the water");
        near(h, felt.clothing(), 3.5f, "a wet tunic");
        Temperature.second(player, body, felt);
        h.setBlock(1, 1, 1, Blocks.AIR);
        player.doTick();
        h.assertTrue(body.wetTicks() == 20 * 120, "wet for " + body.wetTicks());
        felt = Temperature.felt(player, body);
        near(h, felt.wet(), -6, "out of the water");
        near(h, felt.clothing(), 3.5f, "still a wet tunic");
        for (int i = 0; i < 120; i++) Temperature.second(player, body, felt);
        felt = Temperature.felt(player, body);
        near(h, felt.wet(), 0, "dried off");
        near(h, felt.clothing(), 7, "a dry tunic");
        leave(player);
        h.succeed();
    }

    /** Below comfort the core cools, the faster the colder; above it, it warms back to 37 and no further. */
    @GameTest(template = EMPTY)
    public static void theCoreFollows(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (int i = 0; i < 100; i++) Temperature.second(player, body, feeling(-6));
        near(h, body.core(), 37 - 16 * 0.00025f * 100, "after 100 s at -6");
        float was = body.core();
        Temperature.second(player, body, feeling(-30));
        near(h, was - body.core(), 40 * 0.00025f, "a second at -30");
        Temperature.second(player, body, feeling(10));
        near(h, body.core() - (was - 40 * 0.00025f), 0.005f, "a second at comfort");
        body.setCore(35);
        Temperature.second(player, body, feeling(24));
        near(h, body.core(), 35 + 0.005f + 14 * 0.0005f, "a second by a campfire");
        body.setCore(36.995f);
        Temperature.second(player, body, feeling(30));
        h.assertTrue(body.core() == Body.NORMAL_CORE, "warmed past 37 to " + body.core());
        body.setCore(25.0005f);
        Temperature.second(player, body, feeling(-100));
        h.assertTrue(body.core() == 25, "cooled below the lowest to " + body.core());
        body.setCore(30);
        player.setTicksFrozen(10);
        Temperature.second(player, body, feeling(10));
        near(h, body.core(), 30 + 0.005f - 0.05f, "freezing");
        player.setTicksFrozen(player.getTicksRequiredToFreeze());
        body.setCore(30);
        Temperature.second(player, body, feeling(10));
        near(h, body.core(), 30 + 0.005f - 0.1f, "frozen");
        player.setTicksFrozen(0);
        leave(player);
        h.succeed();
    }

    /** Cold damage cools the core: a tenth of a degree a point. */
    @GameTest(template = EMPTY)
    public static void coldDamage(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().freeze(), 2);
        near(h, body.core(), 36.8f, "after two points of freezing");
        hurt(player, player.damageSources().generic(), 2);
        near(h, body.core(), 36.8f, "after two points of anything else");
        leave(player);
        h.succeed();
    }

    /** Four stages by the core temperature, gone on warming up; below the last, a point every four seconds, down and then dead. */
    @GameTest(template = EMPTY)
    public static void hypothermia(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Map<Symptom, Integer> chilled = Map.of(Symptom.CHILLS, 1), shivering = Map.of(Symptom.CHILLS, 1, Symptom.TREMOR, 1, Symptom.WEAKNESS, 1),
                numb = Map.of(Symptom.CHILLS, 2, Symptom.TREMOR, 2, Symptom.WEAKNESS, 2, Symptom.DROWSINESS, 1),
                freezing = Map.of(Symptom.CHILLS, 2, Symptom.TREMOR, 2, Symptom.WEAKNESS, 2, Symptom.DROWSINESS, 2);
        body.setCore(36.05f);
        feels(h, player, Map.of());
        body.setCore(35.95f);
        feels(h, player, chilled);
        body.setCore(35.05f);
        feels(h, player, chilled);
        body.setCore(34.95f);
        feels(h, player, shivering);
        body.setCore(33.05f);
        feels(h, player, shivering);
        body.setCore(32.95f);
        feels(h, player, numb);
        body.setCore(31.05f);
        feels(h, player, numb);
        body.setCore(30.95f);
        feels(h, player, freezing);
        float health = body.total();
        for (int i = 0; i < 3; i++) Temperature.second(player, body, feeling(-50));
        h.assertTrue(body.total() == health, "hurt within four seconds: " + health + " -> " + body.total());
        Temperature.second(player, body, feeling(-50));
        near(h, health - body.total(), 1, "the fourth second");
        for (int i = 0; i < 4; i++) Temperature.second(player, body, feeling(-50));
        near(h, health - body.total(), 2, "the eighth second");
        body.setCore(37);
        feels(h, player, Map.of());
        MedicalConfig.with(MedicalConfig.FREEZING_DAMAGE, 100.0, () -> {
            body.setCore(30);
            // The first blow downs them; the cold goes on till it kills.
            for (int i = 0; i < 60 && !player.isDeadOrDying(); i++) Temperature.second(player, body, feeling(-50));
        });
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.hypothermia"), "died of " + death);
        leave(player);
        h.succeed();
    }

    /** Off, or in creative: 37 and nothing felt. */
    @GameTest(template = EMPTY)
    public static void offAndCreative(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setCore(30);
        MedicalConfig.without(Subsystem.TEMPERATURE, () -> {
            feels(h, player, Map.of());
            Temperature.second(player, body, feeling(-50));
            h.assertTrue(body.core() == Body.NORMAL_CORE, "still at " + body.core() + " with the temperature off");
        });
        body.setCore(30);
        player.setGameMode(GameType.CREATIVE);
        Temperature.second(player, body, feeling(-50));
        h.assertTrue(body.core() == Body.NORMAL_CORE, "still at " + body.core() + " in creative");
        leave(player);
        h.succeed();
    }

    /**
     * What the thermometer and the scanner read (the scanner calls a chilled player not clear); and the core, wetness,
     * something hot eaten and the cold's count towards its next point are saved. Changes the biome around it.
     */
    @GameTest(template = EMPTY, batch = "temperature_readings")
    public static void readings(GameTestHelper h) {
        ServerPlayer player = survivor(h), other = survivor(h);
        Body body = Bodies.of(player);
        biome(h, player, Biomes.PLAINS);
        body.setCore(35.84f);
        Component self = ThermometerItem.reading(player, player);
        h.assertTrue(self.getContents() instanceof TranslatableContents t && t.getKey().equals("apoc_medical.thermometer.self")
                && t.getArgs()[0].equals("35.8") && t.getArgs()[1].equals("18"), "read " + self);
        Component of = ThermometerItem.reading(other, player);
        h.assertTrue(of.getContents() instanceof TranslatableContents t && t.getKey().equals("apoc_medical.thermometer.other"), "read " + of);
        Scan scan = Scan.of(7, body, 18);
        h.assertTrue(scan.core() == 35.84f && scan.felt() == 18 && scan.cold() == 1 && !scan.clear(), "scanned as " + scan);
        body.setCore(37);
        h.assertTrue(Scan.of(7, body, 18).clear(), "warm, scanned as " + Scan.of(7, body, 18));
        body.setCore(35.84f);
        body.setWetTicks(300);
        body.setWarmFoodTicks(400);
        body.freezingSecond();
        body.freezingSecond();
        CompoundTag saved = body.serializeNBT(h.getLevel().registryAccess());
        Body loaded = new Body();
        loaded.deserializeNBT(h.getLevel().registryAccess(), saved);
        h.assertTrue(loaded.core() == 35.84f && loaded.wetTicks() == 300 && loaded.warmFoodTicks() == 400 && loaded.freezingSecond() == 3,
                "loaded " + loaded.core() + ", " + loaded.wetTicks() + ", " + loaded.warmFoodTicks());
        Body fresh = new Body();
        fresh.deserializeNBT(h.getLevel().registryAccess(), new Body().serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(fresh.core() == Body.NORMAL_CORE, "a new body at " + fresh.core());
        leave(player);
        leave(other);
        h.succeed();
    }

    /** Felt at {@code celsius} in all, the place alone. */
    private static Temperature.Felt feeling(float celsius) {
        return new Temperature.Felt(celsius, 0, 0, 0, 0, 0, 0, 0);
    }

    /** All around the player: which biome a block is in is blurred over a few blocks. */
    private static void biome(GameTestHelper h, ServerPlayer player, ResourceKey<Biome> biome) {
        FillBiomeCommand.fill(h.getLevel(), player.blockPosition().offset(-8, -8, -8), player.blockPosition().offset(8, 8, 8),
                h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome));
    }

    private static void near(GameTestHelper h, float actual, float expected, String what) {
        h.assertTrue(Math.abs(actual - expected) < CLOSE, what + ": " + actual + ", expected " + expected);
    }

    private static void feels(GameTestHelper h, ServerPlayer player, Map<Symptom, Integer> symptoms) {
        Map<Symptom, Integer> felt = BodySync.state(player, Bodies.of(player)).feel().symptoms().felt();
        h.assertTrue(felt.equals(symptoms), "feels " + felt + ", expected " + symptoms);
    }
}
