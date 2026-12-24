package dev.apoc.fx.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.tone.Tone;
import dev.apoc.fx.tone.ToneRules;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the world's tone does to a colour, and which textures it takes. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class ToneGameTests {
    private static final String EMPTY = "gametest/empty";

    @GameTest(template = EMPTY)
    public static void aToneDrawsTowardGreyAndKeepsTheRest(GameTestHelper h) {
        h.assertTrue(Tone.NONE.rgb(0xFF7BA9FF) == 0xFF7BA9FF, "no tone changed a colour");
        // Pure green is as bright as grey 150.
        h.assertTrue(new Tone(0, 1, 1, 1).rgb(0x8000FF00) == 0x80969696, "saturation 0 is not the grey of its brightness, or the top byte changed");
        h.assertTrue(new Tone(1, 0.5f, 1, 2).rgb(0x646464) == 0x3264C8, "the channels are not multiplied one by one");
        h.assertTrue(new Tone(1, 4, 4, 4).rgb(0xFFFFFF) == 0xFFFFFF, "a channel ran over");
        Tone t = new Tone(0.6f, 0.9f, 1, 0.8f);
        int rgb = t.rgb(0x40A06030), abgr = t.abgr(0x403060A0);
        h.assertTrue((abgr & 255) == (rgb >> 16 & 255) && (abgr >> 8 & 255) == (rgb >> 8 & 255) && (abgr >> 16 & 255) == (rgb & 255)
                && abgr >>> 24 == 0x40, "a texture's pixel is toned another way than a colour");
        h.assertTrue(new Tone(1, 1, 1, 1, 0.5f).abgr(0x80FFFFFF) == 0x40FFFFFF, "half the opacity is not half of what the texture covers");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void theFirstRuleThatFitsDecides(GameTestHelper h) {
        ToneRules a = parse(h, """
                {"sprites": [{"namespaces": ["minecraft"], "paths": "block/.*torch"},
                             {"namespaces": ["minecraft", "other"], "paths": "block/.*", "tone": {"saturation": 0.5}}],
                 "biome": {"sky": {"saturation": 0.7}, "fog": {"saturation": 0.7}}}""");
        ToneRules b = parse(h, """
                {"sprites": [{"namespaces": ["minecraft"], "paths": "(block|item)/.*", "tone": {"saturation": 0.1}}],
                 "biome": {"sky": {"multiply": [1, 1, 0.5]}}}""");
        ToneRules rules = ToneRules.join(List.of(a, b));
        h.assertTrue(rules.sprite(sprite("minecraft:block/wall_torch")).isNone(), "a texture left out was toned");
        h.assertTrue(rules.sprite(sprite("other:block/planks")).saturation() == 0.5f, "a texture of a mod named was not toned");
        h.assertTrue(rules.sprite(sprite("minecraft:block/planks")).saturation() == 0.5f, "a later rule overruled the first");
        h.assertTrue(rules.sprite(sprite("minecraft:item/apple")).saturation() == 0.1f, "the second file's rule does not count");
        h.assertTrue(rules.sprite(sprite("ours:block/planks")).isNone(), "a mod nobody named was toned");
        h.assertTrue(rules.biome(BiomeColor.SKY).equals(new Tone(1, 1, 1, 0.5f)), "the last file does not decide the sky");
        h.assertTrue(rules.biome(BiomeColor.FOG).saturation() == 0.7f, "the first file's fog is gone");
        h.assertTrue(rules.biome(BiomeColor.WATER).isNone(), "water nobody named was toned");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void badRulesAreRefused(GameTestHelper h) {
        for (String bad : List.of("{\"sprites\": [{\"namespaces\": [\"minecraft\"], \"paths\": \"block/(\"}]}", "{\"biome\": {\"lava\": {}}}",
                "{\"biome\": {\"sky\": {\"multiply\": [1, 1]}}}", "{\"biome\": {\"sky\": {\"saturation\": -1}}}")) {
            h.assertTrue(ToneRules.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(bad)).isError(), "taken as good: " + bad);
        }
        h.succeed();
    }

    private static ToneRules parse(GameTestHelper h, String json) {
        var read = ToneRules.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
        h.assertTrue(read.isSuccess(), "good rules refused: " + read.error().map(e -> e.message()).orElse(""));
        return read.getOrThrow();
    }

    private static ResourceLocation sprite(String id) {
        return ResourceLocation.parse(id);
    }
}
