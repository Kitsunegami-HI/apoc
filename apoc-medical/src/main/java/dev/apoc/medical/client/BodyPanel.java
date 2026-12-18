package dev.apoc.medical.client;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.net.TreatPackets;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The player's body on the integrated screen's status tab (lib 1.25.0 {@link StatusPanel}), from what the server sends
 * his HUD ({@link BodyState}): the figure in his skin, each part in the HUD's colours with its wounds' marks; beside it
 * down, out cold or the lethal wound with their clocks, the wounds by name, the pain, being out of breath, and the
 * symptoms (an infection, an overdose and the like show only as these, as everywhere: design doc, medical). Under it a
 * button that opens his medical screen, as J does; so does a click on the figure.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class BodyPanel implements StatusPanel {
    /** First of the panels. */
    static final int ORDER = 100;
    private static final int LINE = 10, GAP = 6, MARK_COLUMN = 10;

    private @Nullable BodyFigure figure;
    private @Nullable UiButton open;

    @SubscribeEvent
    static void add(StatusPanelsEvent event) {
        event.add(new BodyPanel());
    }

    @Override
    public int order() {
        return ORDER;
    }

    @Override
    public Component title() {
        return Component.translatable("apoc_medical.panel.title");
    }

    /** The figure's scale: larger where the panel has a wide box of its own (the screen in one column, on a wide window). */
    static int scale(int width) {
        return width >= 300 ? 3 : 2;
    }

    @Override
    public int height(int width) {
        BodyState state = ClientBody.get();
        if (state == null) return 0;
        int figure = BodyFigure.HEIGHT * scale(width);
        int lines = lines(state).size() * LINE;
        return Math.max(figure, lines) + GAP + UiSkin.get().buttonHeight();
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {
        BodyState state = ClientBody.get();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || mc.player == null) return;
        int scale = scale(width);
        if (figure == null || figure.getWidth() != BodyFigure.WIDTH * scale) {
            figure = new BodyFigure(x, y, scale, mc.player, ClientBody::get, () -> null, part -> openScreen());
        }
        figure.setPosition(x, y);
        figure.render(g, mouseX, mouseY, partialTick);
        UiSkin skin = UiSkin.get();
        int tx = x + figure.getWidth() + GAP, ty = y, room = x + width - tx;
        int bottom = y + height - UiSkin.get().buttonHeight() - GAP;
        List<Line> lines = lines(state);
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (ty + LINE > bottom && i < lines.size() - 1) {
                UiDraw.textIn(g, Component.translatable("apoc_medical.panel.more", lines.size() - i), new Rect(tx + MARK_COLUMN, ty, room - MARK_COLUMN, LINE),
                        skin.colour(UiSkin.MUTED));
                break;
            }
            if (line.injury() != null) BodyHud.mark(g, mc.getGuiSprites(), line.injury(), line.treated(), tx, ty);
            boolean cut = UiDraw.textIn(g, line.text(), new Rect(tx + MARK_COLUMN, ty, room - MARK_COLUMN, LINE), line.colour());
            if (cut && new Rect(tx, ty, room, LINE).contains(mouseX, mouseY)) {
                UiLayer ui = UiLayer.current();
                if (ui != null) ui.tooltip(line.text());
            }
            ty += LINE;
        }
        if (open == null) {
            open = new UiButton(0, 0, 0, 0, Component.translatable("apoc_medical.panel.open", MedicalKeys.OPEN.getTranslatedKeyMessage()), b -> openScreen());
        }
        Rect button = new Rect(x, y + height - skin.buttonHeight(), Math.min(width, Math.max(90, UiDraw.font().width(open.getMessage()) + 16)), skin.buttonHeight());
        open.setRectangle(button.width(), button.height(), button.x(), button.y());
        open.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (open != null && open.isMouseOver(mouseX, mouseY)) {
            open.onPress();
            return true;
        }
        if (figure != null && figure.isMouseOver(mouseX, mouseY)) {
            openScreen();
            return true;
        }
        return false;
    }

    /** His medical screen, on himself, as J opens it: if the server has apoc-medical. */
    private static void openScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null && mc.getConnection().hasChannel(TreatPackets.UseOnPart.TYPE)) {
            mc.setScreen(new MedicalScreen(mc.player, mc.player, null));
        }
    }

    /** One line beside the figure: its words and colour, and the mark of the wound it is about (null for none). */
    record Line(Component text, int colour, @Nullable ResourceLocation injury, boolean treated) {
        static Line of(Component text, int colour) {
            return new Line(text, colour, null, false);
        }
    }

    /**
     * What is said beside the figure, as the HUD says it: down, out cold or fainted, or the lethal wound, with the clock;
     * each kind of wound, those not treated first, with how many; the pain; out of breath; the symptoms. Nothing wrong:
     * one line that says so.
     */
    static List<Line> lines(BodyState state) {
        List<Line> out = new ArrayList<>();
        BodyState.DownState down = state.down();
        if (down.downed()) {
            out.add(Line.of(Component.translatable(down.unconscious() ? "apoc_medical.hud.unconscious" : "apoc_medical.hud.downed",
                    HudMath.clock(down.downedSeconds())), 0xFFE03030));
        } else if (down.faintSeconds() > 0) {
            out.add(Line.of(Component.translatable("apoc_medical.hud.fainted", HudMath.clock(down.faintSeconds())), 0xFFE0A040));
        }
        if (down.lethal() && !down.downed()) {
            out.add(Line.of(down.stabilized() ? Component.translatable("apoc_medical.hud.lethal.stabilized")
                    : Component.translatable("apoc_medical.hud.lethal", HudMath.clock(down.lethalSeconds())), 0xFFE03030));
        }
        Map<ResourceLocation, int[]> wounds = new LinkedHashMap<>();
        for (BodyState.PartState part : state.parts()) {
            for (BodyState.WoundState wound : part.wounds()) wounds.computeIfAbsent(wound.injury(), k -> new int[2])[wound.treated() ? 1 : 0]++;
        }
        wounds.forEach((injury, c) -> {
            if (c[0] > 0) out.add(new Line(Component.translatable("apoc_medical.hud.wound", Component.translatable(BodyHud.key(injury)), c[0]),
                    HudMath.injuryColor(injury), injury, false));
        });
        wounds.forEach((injury, c) -> {
            if (c[1] > 0) out.add(new Line(Component.translatable("apoc_medical.hud.wound.treated", Component.translatable(BodyHud.key(injury)), c[1]),
                    HudMath.TREATED, injury, true));
        });
        int pain = HudMath.painLevel(state.pain());
        if (pain > 0) out.add(Line.of(Component.translatable("apoc_medical.hud.pain." + pain), 0xFFB070E0));
        if (state.breathless()) out.add(Line.of(Component.translatable("apoc_medical.hud.breathless"), 0xFFD0D0D0));
        for (Component symptom : HudMath.symptomLines(state.feel().symptoms())) out.add(Line.of(symptom, 0xFFC8A078));
        if (out.isEmpty()) out.add(Line.of(Component.translatable("apoc_medical.panel.fine"), UiSkin.get().colour(UiSkin.POSITIVE)));
        return out;
    }
}
