package dev.apoc.raid.disaster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class DisasterKindTest {
    private static final long MIN = DisasterKind.TICKS_PER_MINUTE;

    private static DisasterKind parse(String json) {
        return DisasterKind.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    /** The ash storm as the mod ships it. */
    private static DisasterKind ashStorm() throws Exception {
        return shipped("ash_storm");
    }

    private static DisasterKind shipped(String name) throws Exception {
        try (InputStream in = DisasterKindTest.class.getResourceAsStream("/data/apoc_raid/apoc_raid/disaster/" + name + ".json")) {
            JsonElement json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return DisasterKind.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        }
    }

    @Test
    void theAshStormReadsAsDesigned() throws Exception {
        DisasterKind k = ashStorm();
        assertEquals(1, k.weight());
        assertEquals(1, k.reach());
        assertEquals((3 + 18 + 4) * MIN, k.longestTicks(), "warning, the longest eye, its clearing");
        assertEquals(0.6f, k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "frozen"))));
        assertEquals(1f, k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "wilds"))));
        assertEquals(1f, k.intensity(Optional.empty()));
        assertTrue(k.comesIn(ResourceLocation.withDefaultNamespace("overworld")), "no dimensions listed: everywhere cut into regions");

        DisasterEffect.Director d = k.effect(DisasterEffect.Director.class).orElseThrow();
        assertEquals(1.3, d.budget(), 1e-9);
        assertEquals(Optional.of(16.0), d.minDistance());
        assertEquals(Optional.of(40.0), d.maxDistance());
        assertEquals(Optional.of(24.0), d.sight());
        assertEquals(0.5, d.behind(), 1e-9);
        assertEquals(Optional.of(0.9), d.noiseLean());
        assertEquals(0.6, d.followRange(), 1e-9);
        assertEquals(0.6, k.effect(DisasterEffect.Noise.class).orElseThrow().factor(), 1e-9);
        DisasterEffect.Extraction e = k.effect(DisasterEffect.Extraction.class).orElseThrow();
        assertEquals(Optional.of(32.0), e.beam());
        assertEquals(Optional.of(64.0), e.campBeam());
        assertEquals(1.6, e.signalFactor(), 1e-9);
        DisasterEffect.Region r = k.effect(DisasterEffect.Region.class).orElseThrow();
        assertEquals(10f, r.miasma());
        assertTrue(r.eyeEpoch());
        DisasterEffect.Exposure x = k.effect(DisasterEffect.Exposure.class).orElseThrow();
        assertEquals(0.05, x.exhaustion(), 1e-9);
        assertEquals(Optional.of(Disasters.ASH_MASKS), x.protection());
        DisasterEffect.Drops drops = k.effect(DisasterEffect.Drops.class).orElseThrow();
        assertEquals(0.25, drops.chance(), 1e-9);
        assertEquals(0.5, drops.minIntensity(), 1e-9);
    }

    /** On the frozen seas it is as in the snow country: a cold wave comes in full, acid rain not at all, and an ash storm is weaker. The open sea is like any land. */
    @Test
    void theFrozenSeasHaveTheSnowCountrysWeather() throws Exception {
        for (String name : List.of("cold_wave", "acid_rain", "ash_storm")) {
            DisasterKind k = shipped(name);
            float ice = k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "ice_sea")));
            assertEquals(k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "frozen"))), ice, name);
            assertEquals(name.equals("cold_wave") ? 1 : name.equals("acid_rain") ? 0 : 0.6f, ice, name);
            assertEquals(k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "wilds"))), k.intensity(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_raid", "sea"))), name);
        }
    }

    /** What it names on the client is there: both atmospheres, read as apoc-fx reads them, with nothing out of range. */
    @Test
    void theAshStormsAtmospheresAreThere() throws Exception {
        DisasterKind k = ashStorm();
        for (ResourceLocation id : List.of(k.atmosphere().orElseThrow(), k.warningAtmosphere().orElseThrow())) {
            String file = "/assets/" + id.getNamespace() + "/apoc_fx/atmosphere/" + id.getPath() + ".json";
            try (InputStream in = DisasterKindTest.class.getResourceAsStream(file)) {
                JsonElement json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                AtmosphereProfile profile = AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
                // Only its signs point the way: in the storm itself a dark side to the sky would show up what stands before it.
                assertEquals(id.equals(k.warningAtmosphere().get()), profile.haze().orElseThrow().directional() > 0, id + "'s haze towards the eye");
                assertTrue(profile.flash().isEmpty(), id + " flashes");
                // Written back and read again it is the same: nothing was clamped into range on the way in.
                JsonElement back = AtmosphereProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).getOrThrow();
                assertEquals(json.getAsJsonObject().getAsJsonObject("haze").get("visibility").getAsFloat(),
                        back.getAsJsonObject().getAsJsonObject("haze").get("visibility").getAsFloat());
            }
        }
        assertEquals(Optional.of(Disasters.ASH_STORM_WIND.getId()), k.sounds().loop());
        assertEquals(Optional.of(Disasters.ASH_STORM_WARNING.getId()), k.sounds().warning());
    }

    @Test
    void anEmptyKindTakesTheDefaults() {
        DisasterKind k = parse("{}");
        assertEquals(1, k.weight());
        assertEquals(List.of(), k.effects());
        assertEquals(3, k.warning());
        assertEquals(12, k.activeMin());
        assertEquals(18, k.activeMax());
        assertEquals(DisasterKind.Sounds.NONE, k.sounds());
        assertFalse(k.effect(DisasterEffect.Noise.class).isPresent());
    }

    @Test
    void effectsWriteBackTheSame() {
        DisasterEffect drops = new DisasterEffect.Drops(Items.FLINT, 0.5, 0.2);
        JsonElement json = DisasterEffect.CODEC.encodeStart(JsonOps.INSTANCE, drops).getOrThrow();
        assertEquals("apoc_raid:drops", json.getAsJsonObject().get("type").getAsString());
        assertEquals(drops, DisasterEffect.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void badDataIsRefused() {
        assertTrue(DisasterKind.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"effects\": [{\"type\": \"apoc_raid:volcano\"}]}")).isError(), "an unknown effect type");
        assertTrue(DisasterKind.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"active_min\": 20, \"active_max\": 10}")).isError(), "active_max below active_min");
        assertTrue(DisasterKind.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"reach\": 4}")).isError(), "a reach past 3");
        assertTrue(DisasterKind.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"region_types\": {\"apoc_raid:wilds\": 1.5}}")).isError(), "a strength past 1");
    }

    @Test
    void effectsLerpFromNoneToFull() {
        assertEquals(1, DisasterEffect.lerp(0, 1, 0.6), 1e-9);
        assertEquals(0.8, DisasterEffect.lerp(0.5, 1, 0.6), 1e-9);
        assertEquals(0.6, DisasterEffect.lerp(1, 1, 0.6), 1e-9);
        assertEquals(0.6, DisasterEffect.lerp(2, 1, 0.6), 1e-9, "past full stays full");
    }

    @Test
    void theStartWindowKeepsClearOfTheSurge() {
        DisasterRules rules = DisasterRules.DEFAULT;
        // A calm of 100 minutes from tick 0; a disaster of at most 25 minutes.
        DisasterRules.Window w = rules.window(0, 100 * MIN, 25 * MIN).orElseThrow();
        assertEquals(15 * MIN, w.from(), "at least 15 minutes into the calm");
        assertEquals((100 - 10 - 25) * MIN, w.to(), "over at least 10 minutes before the warning");
        assertEquals(w.from(), w.at(0));
        assertEquals(w.to(), w.at(0.999999999));
        long mid = w.at(0.5);
        assertTrue(mid > w.from() && mid < w.to());
        assertTrue(rules.window(0, 49 * MIN, 25 * MIN).isEmpty(), "a calm too short for it");
        assertTrue(rules.window(0, 50 * MIN, 25 * MIN).isPresent(), "just long enough");
    }

    @Test
    void directionsAreTheEightWinds() {
        assertEquals("north", Disasters.direction(0, -10));
        assertEquals("east", Disasters.direction(10, 0));
        assertEquals("south", Disasters.direction(0, 10));
        assertEquals("west", Disasters.direction(-10, 0));
        assertEquals("northwest", Disasters.direction(-10, -10));
        assertEquals("southeast", Disasters.direction(10, 11));
    }
}
