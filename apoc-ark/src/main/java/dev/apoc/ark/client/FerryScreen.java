package dev.apoc.ark.client;

import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryPayloads;
import dev.apoc.ark.landing.PodLaunches;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The ferry screen: the map, and beside it a button for each place the ferry flies to: the camp, and each safehouse
 * under the ark, marked on the map by the same name. Pressing one sends it off; the server checks again.
 */
public final class FerryScreen extends Screen {
    private static final int BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, GAP = 6;

    private final FerryPayloads.OpenFerryScreen open;

    private FerryScreen(FerryPayloads.OpenFerryScreen open) {
        super(Component.translatable("apoc_ark.ferry_screen.title"));
        this.open = open;
    }

    /** Opens the screen the server asked for. */
    public static void open(FerryPayloads.OpenFerryScreen open) {
        Minecraft.getInstance().setScreen(new FerryScreen(open));
    }

    @Override
    protected void init() {
        int size = LandingMap.size(width, height);
        addRenderableWidget(LandingMap.widget(open.area(), width, height, () -> LandingMap.places(open.area(), open.safehouses())));
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds((width - BUTTON_WIDTH) / 2, LandingMap.TOP + size + 22, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        // As many as there is room for: the nearest the camp come first.
        place(0, Component.translatable("apoc_ark.pod_screen.camp_marker"), PodLaunches.CAMP, BlockPos.ZERO);
        for (int i = 0; i < Math.min(open.safehouses().size(), size / (BUTTON_HEIGHT + GAP) - 1); i++) {
            place(i + 1, Component.translatable("apoc_ark.pod_screen.safehouse", i + 1), FerryBerth.SAFEHOUSE, open.safehouses().get(i));
        }
    }

    /** The {@code index}th button of those beside the map. */
    private void place(int index, Component label, ResourceLocation to, BlockPos target) {
        int left = (width - LandingMap.size(width, height)) / 2;
        int wide = Math.min(BUTTON_WIDTH, left - 2 * GAP);
        addRenderableWidget(Button.builder(label, b -> {
            PacketDistributor.sendToServer(new FerryPayloads.FerryChoice(open.desk(), to, target));
            onClose();
        }).bounds(left - GAP - wide, LandingMap.TOP + index * (BUTTON_HEIGHT + GAP), wide, BUTTON_HEIGHT).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("apoc_ark.ferry_screen.hint"), width / 2, LandingMap.TOP + LandingMap.size(width, height) + 7, 0xC0C0C0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
