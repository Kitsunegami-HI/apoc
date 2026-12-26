package dev.apoc.mobs.anatomy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

/** The anatomies as data (what takes a part off and what bursts it), and a body's state as it is saved and as clients get it. */
class AnatomyTest {
    /** The anatomies shipped: what an iron sword (6) takes off, and in how many blows. */
    @Test
    void whatIsShippedIsRead() throws IOException {
        Anatomy.Limbs plain = shipped("infected"), elite = shipped("elite");
        assertEquals(new Anatomy.Part(8, 0.6F, 2.5F), plain.part(Limb.LEFT_LEG), "a part says only what is not as usual");
        assertEquals(new Anatomy.Part(15, 0.4F, 2.5F), plain.part(Limb.HEAD));
        assertEquals(2.5F, plain.trunkBurst());
        for (Limb limb : Limb.ALL) {
            assertTrue(6 / plain.part(limb).health() >= plain.part(limb).sever(), "an iron sword never takes the " + limb + " off");
            assertTrue(6 / elite.part(limb).health() >= elite.part(limb).sever(), "an iron sword never takes an elite's " + limb + " off");
        }
    }

    /** What would burst before it could be struck off is a mistake in the data. */
    @Test
    void severingMoreThanBurstingIsRefused() {
        assertTrue(Anatomy.Part.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"health\": 8, \"sever\": 3}")).error().isPresent());
        assertTrue(Anatomy.Part.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"health\": 8, \"sever\": 3, \"burst\": 3}")).error().isEmpty());
    }

    /** Every limb's state and the burst body, through what clients are sent and through the save. */
    @Test
    void theStateSurvivesTheBitsAndTheSave() {
        AnatomyState state = new AnatomyState();
        assertEquals(0, state.limbBits());
        state.setLimb(Limb.RIGHT_ARM, Limb.State.CRIPPLED);
        state.setLimb(Limb.LEFT_LEG, Limb.State.BURST);
        state.setLimb(Limb.HEAD, Limb.State.SEVERED);
        assertFalse(AnatomyState.burstFromBits(state.limbBits()));
        state.setBurst();
        AnatomyState loaded = AnatomyState.CODEC.parse(NbtOps.INSTANCE, AnatomyState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()).getOrThrow();
        assertEquals(state.limbBits(), loaded.limbBits());
        assertTrue(loaded.burst() && AnatomyState.burstFromBits(loaded.limbBits()));
        for (Limb limb : Limb.ALL) {
            assertEquals(state.limb(limb), AnatomyState.limbFromBits(loaded.limbBits(), limb), limb.toString());
        }
    }

    private static Anatomy.Limbs shipped(String name) throws IOException {
        File file = new File(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs/anatomy/" + name + ".json");
        return Anatomy.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file.toPath()))).getOrThrow().limbs().orElseThrow();
    }
}
