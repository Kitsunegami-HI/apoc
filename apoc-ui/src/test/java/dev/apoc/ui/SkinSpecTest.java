package dev.apoc.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SkinSpecTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));

    @Test
    void coloursReadInBothForms() {
        assertEquals(Optional.of(0xFF102030), SkinSpec.parseColour("#102030"));
        assertEquals(Optional.of(0x80102030), SkinSpec.parseColour("#80102030"));
        assertEquals(Optional.of(0xFFABCDEF), SkinSpec.parseColour("#abcdef"));
        assertEquals(Optional.empty(), SkinSpec.parseColour("102030"));
        assertEquals(Optional.empty(), SkinSpec.parseColour("#1020"));
        assertEquals(Optional.empty(), SkinSpec.parseColour("#10203G"));
        assertEquals("#80102030", SkinSpec.formatColour(0x80102030));
        assertEquals("#102030", SkinSpec.formatColour(0xFF102030));
    }

    @Test
    void sectionsGiveColoursAndSizes() {
        SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseString("""
                {"name": "A", "shadow": true,
                 "text": {"body": "#E2DCD0", "title": "#EFBB8E"},
                 "spacing": {"padding": 8, "text_dy": 6},
                 "mymod": {"wound": "#C04040", "pulse_ms": 300}}"""));
        assertTrue(parsed.problems().isEmpty(), parsed.problems().toString());
        assertEquals(Optional.of("A"), parsed.spec().name());
        assertEquals(Optional.of(true), parsed.spec().shadow());
        assertEquals(0xFFE2DCD0, parsed.spec().colours().get("text.body"));
        assertEquals(0xFFC04040, parsed.spec().colours().get("mymod.wound"));
        assertEquals(8, parsed.spec().metrics().get("spacing.padding"));
        assertEquals(6, parsed.spec().metrics().get("spacing.text_dy"), "unknown keys are kept");
        assertEquals(300, parsed.spec().metrics().get("mymod.pulse_ms"));
    }

    @Test
    void badEntriesAreSkippedAndReported() {
        SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseString("""
                {"text": {"body": "#FFFFFF", "title": "red", "muted": true},
                 "spacing": {"padding": 8, "gap": -1, "row_height": 2.5},
                 "lines": "#FFFFFF", "shadow": "yes", "name": 3}"""));
        assertEquals(1, parsed.spec().colours().size());
        assertEquals(0xFFFFFFFF, parsed.spec().colours().get("text.body"));
        assertEquals(1, parsed.spec().metrics().size());
        assertEquals(8, parsed.spec().metrics().get("spacing.padding"));
        assertFalse(parsed.spec().shadow().isPresent());
        assertFalse(parsed.spec().name().isPresent());
        assertEquals(7, parsed.problems().size(), parsed.problems().toString());
    }

    @Test
    void aSkinOverAnotherKeepsWhatItDoesNotSay() {
        SkinSpec below = SkinSpec.parse(JsonParser.parseString("""
                {"name": "below", "shadow": true, "text": {"body": "#111111", "title": "#222222"}, "spacing": {"padding": 6}}""")).spec();
        SkinSpec above = SkinSpec.parse(JsonParser.parseString("""
                {"text": {"title": "#333333"}}""")).spec();
        SkinSpec both = above.over(below);
        assertEquals(0xFF111111, both.colours().get("text.body"));
        assertEquals(0xFF333333, both.colours().get("text.title"));
        assertEquals(6, both.metrics().get("spacing.padding"));
        assertEquals(Optional.of(true), both.shadow());
        assertEquals(Optional.of("below"), both.name());
    }

    @Test
    void theDefaultSkinsStyleIsCompleteAndClean() throws IOException {
        SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseString(Files.readString(
                RESOURCES.resolve("assets/apoc_ui/" + Skins.styleFile(Skins.DEFAULT).getPath()))));
        assertTrue(parsed.problems().isEmpty(), parsed.problems().toString());
        Set<String> colours = new HashSet<>(parsed.spec().colours().keySet());
        colours.removeIf(k -> k.startsWith(SkinSpec.TOOLTIP)); // optional
        assertEquals(SkinSpec.STANDARD_COLOURS.keySet(), colours);
        assertEquals(SkinSpec.STANDARD_METRICS.keySet(), parsed.spec().metrics().keySet());
        assertEquals(List.of(), parsed.spec().leftOut());
    }

    @Test
    void leftOutNamesWhatACompleteSkinWouldList() {
        SkinSpec some = SkinSpec.parse(JsonParser.parseString("""
                {"text": {"body": "#111111"}}""")).spec();
        assertTrue(some.leftOut().contains("shadow"));
        assertTrue(some.leftOut().contains("text.title"));
        assertTrue(some.leftOut().contains("spacing.padding"));
        assertFalse(some.leftOut().contains("text.body"));
        assertEquals(List.of(), SkinSpec.STANDARD.leftOut());
    }
}
