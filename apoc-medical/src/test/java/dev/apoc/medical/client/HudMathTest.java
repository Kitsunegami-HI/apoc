package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodyState;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The body HUD's arithmetic. */
class HudMathTest {
    @Test
    void bearingFromWhereThePlayerFaces() {
        // Facing south (yaw 0): something to the south is straight ahead, to the west (-x) on the right.
        assertEquals(0, HudMath.bearing(0, 10, 0), 1e-3);
        assertEquals(90, HudMath.bearing(-10, 0, 0), 1e-3);
        assertEquals(-90, HudMath.bearing(10, 0, 0), 1e-3);
        assertEquals(180, Math.abs(HudMath.bearing(0, -10, 0)), 1e-3);
        // Facing west (yaw 90): west is ahead.
        assertEquals(0, HudMath.bearing(-10, 0, 90), 1e-3);
    }

    @Test
    void painInWords() {
        assertEquals(0, HudMath.painLevel(0.5f));
        assertEquals(1, HudMath.painLevel(1));
        assertEquals(2, HudMath.painLevel(3.5f));
        assertEquals(3, HudMath.painLevel(6));
    }

    @Test
    void partColours() {
        BodyState.PartState full = new BodyState.PartState(10, 10, false, List.of());
        BodyState.PartState heavy = new BodyState.PartState(2, 10, true, List.of());
        BodyState.PartState gone = new BodyState.PartState(0, 10, true, List.of());
        assertEquals(0xFF40B040, HudMath.partColor(full, false, false));
        assertEquals(0xFF303030, HudMath.partColor(gone, false, false));
        assertEquals(0xFF7A1010, HudMath.partColor(full, true, false));
        assertNotEquals(HudMath.partColor(full, false, false), HudMath.partColor(heavy, false, false));
    }

    @Test
    void colorBlindPartColours() {
        BodyState.PartState full = new BodyState.PartState(10, 10, false, List.of());
        BodyState.PartState half = new BodyState.PartState(5, 10, false, List.of());
        BodyState.PartState heavyHalf = new BodyState.PartState(5, 10, true, List.of());
        BodyState.PartState nearlyGone = new BodyState.PartState(1e-7f, 10, true, List.of());
        BodyState.PartState gone = new BodyState.PartState(0, 10, true, List.of());
        assertEquals(0xFF3C9CD8, HudMath.partColor(full, false, true), "whole is sky blue");
        assertEquals(0xFFE8D040, HudMath.partColor(half, false, true), "half is yellow");
        assertEquals(0xFFE08020, HudMath.partColor(heavyHalf, false, true), "heavily hurt starts orange");
        assertEquals(0xFFB0186A, HudMath.partColor(nearlyGone, false, true), "and ends magenta");
        assertEquals(0xFF303030, HudMath.partColor(gone, false, true), "disabled is dark grey in both");
        assertEquals(0xFF5A0830, HudMath.partColor(full, true, true), "a lethal chest is dark magenta");
    }

    @Test
    void vignetteTakesTheStrongest() {
        List<BodyState.PartState> parts = new ArrayList<>();
        for (int i = 0; i < 7; i++) parts.add(new BodyState.PartState(10, 10, false, List.of()));
        BodyState sound = new BodyState(parts, new BodyState.Feel(0, true, false, 0, BodyState.Symptoms.NONE), BodyState.DownState.NONE);
        assertEquals(0, HudMath.vignette(sound), 1e-6);
        BodyState down = new BodyState(parts, new BodyState.Feel(0, false, false, 0, new BodyState.Symptoms(Map.of(), 1)),
                new BodyState.DownState(true, false, 80, 0, true, 0, false, 0));
        assertEquals(0.7f, HudMath.vignette(down), 1e-6);
        assertTrue(HudMath.vignette(down) <= 1);
        BodyState unconscious = new BodyState(parts, new BodyState.Feel(0, false, false, 0, BodyState.Symptoms.NONE),
                new BodyState.DownState(true, true, 30, 0, true, 0, false, 0));
        assertEquals(0.92f, HudMath.vignette(unconscious), 1e-6);
        BodyState blackedOut = new BodyState(parts, new BodyState.Feel(0, false, false, 0, BodyState.Symptoms.NONE),
                new BodyState.DownState(false, false, 0, 10, false, 0, false, 0));
        assertEquals(0.92f, HudMath.vignette(blackedOut), 1e-6);
        BodyState pained = new BodyState(parts, new BodyState.Feel(4, true, false, 0, BodyState.Symptoms.NONE), BodyState.DownState.NONE);
        assertEquals(0.28f, HudMath.vignette(pained), 1e-6);
        BodyState faint = new BodyState(parts, new BodyState.Feel(0, true, false, 0, new BodyState.Symptoms(Map.of(Symptom.FAINTNESS, 1), 0)), BodyState.DownState.NONE);
        assertEquals(0.6f, HudMath.vignette(faint), 1e-6);
    }

    @Test
    void symptomsComeAFewToALine() {
        Map<Symptom, Integer> felt = new EnumMap<>(Symptom.class);
        assertEquals(0, HudMath.symptomLines(new BodyState.Symptoms(felt, 0)).size());
        felt.put(Symptom.FEVER, 2);
        assertEquals(List.of(Component.translatable("apoc_medical.symptom.fever.2")), HudMath.symptomLines(new BodyState.Symptoms(felt, 0)));
        for (Symptom s : List.of(Symptom.WEAKNESS, Symptom.COUGH, Symptom.TREMOR)) felt.put(s, 1);
        List<Component> lines = HudMath.symptomLines(new BodyState.Symptoms(felt, 0));
        assertEquals(2, lines.size(), "three words to a line");
        assertEquals(Component.translatable("apoc_medical.symptom.tremor.1"), lines.getLast());
    }

    @Test
    void scaleKeepsSpritePixelsWhole() {
        // A sprite pixel always covers a whole number of screen pixels, at least one.
        for (int gui = 1; gui <= 6; gui++) {
            for (double hud : new double[] {0.5, 0.75, 1, 1.5, 2, 3}) {
                double screen = HudMath.texelScale(gui, hud) * gui;
                assertEquals(Math.rint(screen), screen, 1e-4, "gui " + gui + ", hud " + hud);
                assertTrue(screen >= 1);
            }
        }
        assertEquals(1, HudMath.texelScale(2, 1), 1e-6);
        assertEquals(0.75f, HudMath.texelScale(4, 0.75), 1e-6);
        assertEquals(2 / 3f, HudMath.texelScale(3, 0.75), 1e-6);
        assertEquals(1, HudMath.texelScale(1, 0.5), 1e-6, "never below one screen pixel");
        assertEquals(2, HudMath.texelScale(3, 2), 1e-6);
    }

    @Test
    void figureShrinksToClearTheChat() {
        // 1280x720 at GUI scale 3 is 240 high, which leaves 94 for a 70-pixel panel above the chat: 1.5 drops to 4/3.
        assertEquals(4 / 3f, HudMath.figureScale(3, 1.5, 70, 94), 1e-6);
        assertEquals(1, HudMath.figureScale(3, 1, 70, 94), 1e-6, "1.0 fits as it is");
        assertEquals(2, HudMath.figureScale(3, 2, 70, 154), 1e-6, "room to spare: as configured");
        assertEquals(1 / 3f, HudMath.figureScale(3, 1, 70, 5), 1e-6, "never below one screen pixel per sprite pixel");
        for (int gui = 1; gui <= 6; gui++) {
            for (double hud : new double[] {0.5, 1, 1.5, 2}) {
                for (double room : new double[] {40, 94, 154, 400}) {
                    float s = HudMath.figureScale(gui, hud, 70, room);
                    double screen = s * gui;
                    assertEquals(Math.rint(screen), screen, 1e-4, "gui " + gui + ", hud " + hud + ", room " + room);
                    assertTrue(70 * s <= room + 1e-4 || screen == 1, "gui " + gui + ", hud " + hud + ", room " + room);
                    assertTrue(s <= HudMath.texelScale(gui, hud) + 1e-6, "never larger than configured");
                }
            }
        }
    }

    @Test
    void oneMarkPerKindOfWound() {
        ResourceLocation bleed = ResourceLocation.fromNamespaceAndPath("apoc_medical", "light_bleed");
        ResourceLocation burn = ResourceLocation.fromNamespaceAndPath("apoc_medical", "burn");
        ResourceLocation fracture = ResourceLocation.fromNamespaceAndPath("apoc_medical", "fracture");
        BodyState.PartState arm = new BodyState.PartState(4, 9, true, List.of(
                new BodyState.WoundState(bleed, 1, true),
                new BodyState.WoundState(burn, 1, true),
                new BodyState.WoundState(bleed, 1, false),
                new BodyState.WoundState(fracture, 1, false)));
        assertEquals(List.of(new HudMath.Mark(bleed, false), new HudMath.Mark(fracture, false), new HudMath.Mark(burn, true)),
                HudMath.marks(arm, 3), "a kind is treated only once all its wounds are");
        assertEquals(List.of(new HudMath.Mark(bleed, false), new HudMath.Mark(fracture, false)), HudMath.marks(arm, 2), "what is left to treat shows first");
        assertEquals(List.of(), HudMath.marks(new BodyState.PartState(9, 9, false, List.of()), 3));
    }

    @Test
    void clock() {
        assertEquals("1:05", HudMath.clock(65));
        assertEquals("0:00", HudMath.clock(-3));
        assertEquals("10:00", HudMath.clock(600));
    }

    /** One a story has laid out for good is not counted down. */
    @Test
    void fainted() {
        assertEquals(Component.translatable("apoc_medical.hud.fainted", "0:05"), HudMath.fainted(5));
        assertEquals(Component.translatable("apoc_medical.hud.fainted.until_woken"), HudMath.fainted(1_000_000));
    }
}
