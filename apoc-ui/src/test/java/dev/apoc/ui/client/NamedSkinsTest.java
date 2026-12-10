package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Skins by id: falling back to the default, what a skin leaves out, sprites, scopes, and panels with their own skin. */
class NamedSkinsTest {
    private static final ResourceLocation UNKNOWN = ResourceLocation.fromNamespaceAndPath("somepack", "no_such_skin");

    @BeforeEach
    void loadSkins() {
        // Copper gives the body colour and the row height; ledger only its own body colour; arcane nothing.
        SkinSpec copper = new SkinSpec(Optional.of("copper"), Optional.of(false),
                Map.of(UiSkin.BODY, 0xFF111111, UiSkin.TITLE, 0xFF222222), Map.of(UiSkin.ROW_HEIGHT, 20));
        SkinSpec ledger = new SkinSpec(Optional.of("ledger"), Optional.of(true), Map.of(UiSkin.BODY, 0xFF333333), Map.of(UiSkin.ROW_HEIGHT, 16));
        UiSkin.load(Map.of(Skins.COPPER, copper, Skins.LEDGER, ledger, Skins.ARCANE, SkinSpec.EMPTY),
                Set.of(Skins.sprite(Skins.COPPER, "panel"), Skins.sprite(Skins.COPPER, "button"), Skins.sprite(Skins.LEDGER, "panel")));
    }

    @AfterEach
    void standardSkins() {
        UiSkin.load(Map.of(), Set.of());
    }

    @Test
    void theFilesOfASkinAreFoundByItsId() {
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_ui", "apoc_ui/skin/ledger.json"), Skins.styleFile(Skins.LEDGER));
        assertEquals(Optional.of(Skins.LEDGER), Skins.ofStyleFile(Skins.styleFile(Skins.LEDGER)));
        assertEquals(Optional.of(ResourceLocation.fromNamespaceAndPath("pack", "merchants/arcane")),
                Skins.ofStyleFile(ResourceLocation.fromNamespaceAndPath("pack", "apoc_ui/skin/merchants/arcane.json")));
        assertEquals(Optional.empty(), Skins.ofStyleFile(ResourceLocation.fromNamespaceAndPath("pack", "apoc_ui/skin/.json")));
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_ui", "skin/arcane/panel"), Skins.sprite(Skins.ARCANE, "panel"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_ui", "textures/gui/sprites/skin/arcane/panel.png"),
                Skins.spriteFile(Skins.sprite(Skins.ARCANE, "panel")));
        assertEquals(Optional.of(Skins.sprite(Skins.ARCANE, "panel")), Skins.ofSpriteFile(Skins.spriteFile(Skins.sprite(Skins.ARCANE, "panel"))));
    }

    @Test
    void anUnknownIdIsTheDefaultAndReportedOnce() {
        assertSame(UiSkin.byDefault(), UiSkin.of(UNKNOWN));
        assertSame(UiSkin.byDefault(), UiSkin.of(UNKNOWN));
        assertSame(UiSkin.byDefault(), UiSkin.of(null));
        assertEquals(Set.of(UNKNOWN), UiSkin.reportedUnknown(), "reported once, and only the unknown id");
        assertFalse(UiSkin.exists(UNKNOWN));
        assertTrue(UiSkin.exists(Skins.LEDGER));
        assertEquals(Skins.COPPER, UiSkin.byDefault().id());
        // Loading the skins again forgets what was reported, in case a pack now has it.
        UiSkin.load(Map.of(), Set.of());
        assertEquals(Set.of(), UiSkin.reportedUnknown());
    }

    @Test
    void whatASkinLeavesOutComesFromTheDefault() {
        UiSkin ledger = UiSkin.of(Skins.LEDGER);
        assertEquals(0xFF333333, ledger.colour(UiSkin.BODY), "its own");
        assertEquals(0xFF222222, ledger.colour(UiSkin.TITLE), "the default's");
        assertEquals(16, ledger.rowHeight());
        assertTrue(ledger.textShadow());
        assertEquals(SkinSpec.STANDARD_METRICS.get(UiSkin.PADDING), ledger.padding(), "the library's, under the default");
        UiSkin arcane = UiSkin.of(Skins.ARCANE);
        assertEquals(0xFF111111, arcane.colour(UiSkin.BODY));
        assertEquals(20, arcane.rowHeight());
        assertFalse(arcane.textShadow());
    }

    @Test
    void tooltipTextTakesTheTooltipSectionElseTheTextColour() {
        // Copper has a dark-panel price and a tooltip-only body; ledger is light with dark tooltips; arcane gives nothing.
        SkinSpec copper = new SkinSpec(Optional.empty(), Optional.empty(),
                Map.of(UiSkin.BODY, 0xFF111111, UiSkin.PRICE, 0xFF222222, "tooltip.body", 0xFF999999), Map.of());
        SkinSpec ledger = new SkinSpec(Optional.empty(), Optional.empty(),
                Map.of(UiSkin.BODY, 0xFF333333, UiSkin.PRICE, 0xFF444444, "tooltip.price", 0xFFEEEEEE, "somemod.ink", 0xFF555555,
                        "tooltip.somemod.ink", 0xFFDDDDDD), Map.of());
        UiSkin.load(Map.of(Skins.COPPER, copper, Skins.LEDGER, ledger, Skins.ARCANE, SkinSpec.EMPTY), Set.of());

        UiSkin paper = UiSkin.of(Skins.LEDGER);
        assertEquals(0xFFEEEEEE, paper.tooltipColour(UiSkin.PRICE), "its own tooltip colour");
        assertEquals(0xFF444444, paper.colour(UiSkin.PRICE), "panels keep the text colour");
        assertEquals(0xFF333333, paper.tooltipColour(UiSkin.BODY), "none of its own: its text colour, not the default skin's tooltip one");
        assertEquals(SkinSpec.STANDARD_COLOURS.get(UiSkin.MUTED), paper.tooltipColour(UiSkin.MUTED), "neither: as the default skin has it");
        assertEquals(0xFFDDDDDD, paper.tooltipColour("somemod.ink"), "a mod's own colour");
        assertEquals(0xFF777777, paper.tooltipColour("somemod.none", 0xFF777777));
        assertEquals(UiSkin.MISSING_COLOUR, paper.tooltipColour("somemod.none"));

        assertEquals(0xFF999999, UiSkin.byDefault().tooltipColour(UiSkin.BODY));
        assertEquals(0xFF222222, UiSkin.byDefault().tooltipColour(UiSkin.PRICE));
        assertEquals(0xFF999999, UiSkin.of(Skins.ARCANE).tooltipColour(UiSkin.BODY), "a skin that gives neither: the default's");
    }

    @Test
    void aSkinWithoutASpriteDrawsTheDefaultsAndTheDefaultWithoutOneDrawsMissing() {
        UiSkin ledger = UiSkin.of(Skins.LEDGER);
        assertEquals(Skins.sprite(Skins.LEDGER, "panel"), ledger.sprite("panel"));
        assertEquals(Skins.sprite(Skins.COPPER, "button"), ledger.sprite("button"));
        assertEquals(Skins.sprite(Skins.LEDGER, "tooltip"), ledger.sprite("tooltip"), "neither has it: its own, the missing texture");
        assertEquals(Skins.sprite(Skins.COPPER, "panel"), UiSkin.byDefault().sprite("panel"));
        assertEquals(Skins.sprite(Skins.COPPER, "panel"), UiSkin.of(Skins.ARCANE).sprite(UiSprites.PANEL));
        assertEquals(Skins.sprite(Skins.LEDGER, "panel"), ledger.sprite(UiSprites.PANEL), "a library sprite is the skin's");
        ResourceLocation other = ResourceLocation.withDefaultNamespace("hud/hotbar");
        assertEquals(other, ledger.sprite(other), "any other sprite is itself");
    }

    @Test
    void scopesNestAndPutBackWhatWasThere() {
        assertSame(UiSkin.byDefault(), UiSkin.get(), "no screen in a unit test: the default");
        try (UiSkin.Scope a = UiSkin.use(UiSkin.of(Skins.LEDGER))) {
            assertEquals(Skins.LEDGER, UiSkin.get().id());
            assertEquals(Skins.sprite(Skins.LEDGER, "panel"), UiSkin.get().sprite(UiSprites.PANEL));
            try (UiSkin.Scope b = UiSkin.use(UiSkin.of(Skins.ARCANE))) {
                assertEquals(Skins.ARCANE, UiSkin.get().id());
            }
            assertEquals(Skins.LEDGER, UiSkin.get().id());
        }
        assertSame(UiSkin.byDefault(), UiSkin.get());
    }

    /** A widget that keeps the skin in effect when it is made and when it is clicked. */
    private static final class Probe implements GuiEventListener, Renderable, NarratableEntry {
        final Rect rect;
        final ResourceLocation madeIn = UiSkin.get().id();
        @Nullable
        ResourceLocation clickedIn;
        private boolean focused;

        Probe(Rect rect) {
            this.rect = rect;
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            if (!rect.contains(x, y)) return false;
            clickedIn = UiSkin.get().id();
            return true;
        }

        @Override
        public boolean isMouseOver(double x, double y) {
            return rect.contains(x, y);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

        @Override
        public void setFocused(boolean focused) {
            this.focused = focused;
        }

        @Override
        public boolean isFocused() {
            return focused;
        }

        @Override
        public NarrationPriority narrationPriority() {
            return NarrationPriority.NONE;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {}
    }

    private static final class TwoPanels extends UiScreen {
        Panel chart;
        Panel plain;
        Probe inChart;
        Probe outside;
        ResourceLocation chartContentSkin;

        TwoPanels() {
            super(Component.literal("two panels"));
        }

        void build() {
            plain = addPanel(new Panel(new Rect(0, 0, 100, 100), Component.literal("plain")));
            chart = addPanel(new Panel(new Rect(100, 0, 100, 100), Component.literal("chart")).skin(Skins.LEDGER));
            try (UiSkin.Scope in = building(chart)) {
                chartContentSkin = UiSkin.get().id();
                inChart = addRenderableWidget(new Probe(new Rect(110, 10, 20, 20)));
            }
            outside = addRenderableWidget(new Probe(new Rect(10, 10, 20, 20)));
        }
    }

    @Test
    void aPanelWithASkinTakesWhatIsBuiltInsideIt() {
        TwoPanels screen = new TwoPanels();
        screen.skin(Skins.ARCANE);
        assertEquals(Skins.ARCANE, screen.skin().id());
        screen.build();
        assertEquals(Skins.LEDGER, screen.chartContentSkin, "the skin in effect while building the chart");
        assertEquals(Skins.LEDGER, screen.inChart.madeIn);
        assertEquals(Skins.LEDGER, screen.chart.skin().id());
        assertEquals(16, screen.chart.skin().rowHeight());
        assertSame(UiSkin.byDefault(), UiSkin.get(), "building closed: no skin set");

        assertTrue(screen.mouseClicked(115, 15, 0));
        assertEquals(Skins.LEDGER, screen.inChart.clickedIn, "a widget built in the chart takes input in its skin");
        assertTrue(screen.mouseClicked(15, 15, 0));
        assertEquals(Skins.ARCANE, screen.outside.clickedIn, "the rest takes it in the screen's");
        try (UiSkin.Scope in = UiSkin.use(UiSkin.of(Skins.ARCANE))) {
            assertEquals(Skins.ARCANE, screen.plain.skin().id(), "a panel without a skin is in the one in effect");
        }
    }

    @Test
    void aScreenOrPanelNamingAnUnknownSkinDrawsTheDefault() {
        TwoPanels screen = new TwoPanels();
        screen.skin(UNKNOWN);
        assertEquals(Skins.COPPER, screen.skin().id());
        assertEquals(Skins.COPPER, new Panel(new Rect(0, 0, 10, 10), Component.empty()).skin(UNKNOWN).skin().id());
        assertEquals(Set.of(UNKNOWN), UiSkin.reportedUnknown());
    }
}
