package dev.apoc.facility.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.fx.tone.ToneRules;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The rules that draw the world round our blocks in their colours. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class WorldToneGameTests {
    @GameTest(template = "gametest/empty")
    public static void theWorldIsTonedButNotItsLightsNorOurs(GameTestHelper h) throws IOException {
        ToneRules rules;
        try (var in = new InputStreamReader(ApocFacility.class.getResourceAsStream("/assets/apoc_facility/apoc_fx/tone/world.json"), StandardCharsets.UTF_8)) {
            rules = ToneRules.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).getOrThrow();
        }
        for (String toned : List.of("minecraft:block/oak_planks", "minecraft:block/iron_block", "minecraft:block/furnace_front", "minecraft:block/campfire_log",
                "minecraft:block/diamond_ore", "minecraft:entity/chest/normal", "minecraft:entity/signs/oak", "biomesoplenty:block/pine_log")) {
            h.assertFalse(rules.sprite(ResourceLocation.parse(toned)).isNone(), toned + " keeps vanilla's bright colours");
        }
        for (String kept : List.of("minecraft:block/torch", "minecraft:block/lava_still", "minecraft:block/water_still", "minecraft:block/furnace_front_on",
                "minecraft:block/campfire_fire", "minecraft:block/glowstone", "minecraft:block/redstone_lamp_on", "minecraft:block/sea_lantern", "minecraft:block/candle_lit",
                "biomesoplenty:block/glowshroom", "minecraft:item/apple", "apoc_facility:block/town_turf", "tacz:block/gun_smith_table")) {
            h.assertTrue(rules.sprite(ResourceLocation.parse(kept)).isNone(), kept + " is toned");
        }
        for (BiomeColor c : BiomeColor.values()) h.assertFalse(rules.biome(c).isNone(), "a biome's " + c.getSerializedName() + " is not toned");
        h.succeed();
    }
}
