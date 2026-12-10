package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Skins by id, and what one leaves out. */
class NamedSkinsTest {
    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, WHITE = 0xFFFFFFFF;

    private static SkinSpec colours(Map<String, Integer> colours) {
        return new SkinSpec(Optional.empty(), Optional.empty(), colours, Map.of());
    }

    @BeforeEach
    void loadSkins() {
        UiSkin.load(Map.of(Skins.COPPER, colours(Map.of(UiSkin.BODY, RED, UiSkin.PRICE, GREEN)),
                        Skins.LEDGER, colours(Map.of(UiSkin.PRICE, BLUE, "tooltip.price", WHITE))),
                Set.of(Skins.sprite(Skins.COPPER, "panel"), Skins.sprite(Skins.COPPER, "button"), Skins.sprite(Skins.LEDGER, "panel")));
    }

    @AfterEach
    void unload() {
        UiSkin.load(Map.of(), Set.of());
    }

    @Test
    void filesAndIds() {
        ResourceLocation style = ResourceLocation.parse("apoc_ui:apoc_ui/skin/ledger.json");
        assertEquals(style, Skins.styleFile(Skins.LEDGER));
        assertEquals(Skins.LEDGER, Skins.ofStyleFile(style));
        ResourceLocation sprite = Skins.sprite(Skins.LEDGER, "panel");
        ResourceLocation picture = ResourceLocation.parse("apoc_ui:textures/gui/sprites/skin/ledger/panel.png");
        assertEquals(picture, Skins.picture(sprite));
        assertEquals(sprite, Skins.ofPicture(picture));
    }

    @Test
    void anUnknownSkinIsTheDefaultAndLoggedOnce() {
        UiSkin copper = UiSkin.of(Skins.COPPER);
        assertSame(copper, UiSkin.of(null));
        assertEquals(Set.of(), UiSkin.unknown());
        assertSame(copper, UiSkin.of(Skins.ARCANE));
        assertSame(copper, UiSkin.of(Skins.ARCANE));
        assertEquals(Set.of(Skins.ARCANE), UiSkin.unknown());
    }

    @Test
    void whatASkinLeavesOutIsTheDefaults() {
        UiSkin ledger = UiSkin.of(Skins.LEDGER);
        assertEquals(BLUE, ledger.colour(UiSkin.PRICE));
        assertEquals(RED, ledger.colour(UiSkin.BODY));
        assertEquals(SkinSpec.STANDARD_COLOURS.get(UiSkin.MUTED), ledger.colour(UiSkin.MUTED));
        assertEquals(Skins.sprite(Skins.LEDGER, "panel"), ledger.sprite(UiSprites.PANEL));
        assertEquals(Skins.sprite(Skins.COPPER, "button"), ledger.sprite(UiSprites.BUTTON));
        ResourceLocation vanilla = ResourceLocation.withDefaultNamespace("hud/hotbar");
        assertEquals(vanilla, ledger.sprite(vanilla), "not one of the skin's");
    }

    @Test
    void tooltipsHaveColoursOfTheirOwn() {
        UiSkin ledger = UiSkin.of(Skins.LEDGER);
        assertEquals(WHITE, ledger.tooltipColour(UiSkin.PRICE));
        assertEquals(RED, ledger.tooltipColour(UiSkin.BODY), "none: the text colour");
        assertEquals(GREEN, UiSkin.of(null).tooltipColour(UiSkin.PRICE));
    }
}
