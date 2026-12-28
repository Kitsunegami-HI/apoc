package dev.apoc.ark.client;

import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryPayloads;
import dev.apoc.ark.landing.Bearing;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.lib.service.FerryDestinations;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The ferry screen: the map, and beside it the places the ferry flies to: the camp, and each safehouse under the ark,
 * with which way and how far from the camp it is; then where other mods have it go, with what they say of it. Picking one
 * and pressing the button (or a double click) sends it off, or goes on to what that mod asks first; the server checks
 * again. With more than one berth aboard, its title says which the desk sends off.
 */
public final class FerryScreen extends UiScreen {
    /** Somewhere the ferry flies to. */
    private record Place(Component name, Component where, ResourceLocation to, BlockPos target) {}

    private final FerryPayloads.OpenFerryScreen open;
    private final List<Place> places = new ArrayList<>();
    private Place chosen;
    private UiButton go;
    private TextBlock hint;

    private FerryScreen(FerryPayloads.OpenFerryScreen open) {
        super(open.berth() > 0 ? Component.translatable("apoc_ark.ferry_screen.berth", open.berth()) : Component.translatable("apoc_ark.ferry_screen.title"));
        this.open = open;
        places.add(new Place(LandingMap.camp(), Component.translatable("apoc_ark.ferry_screen.below"), PodLaunches.CAMP, BlockPos.ZERO));
        for (int i = 0; i < open.safehouses().size(); i++) {
            BlockPos generator = open.safehouses().get(i);
            Bearing from = Bearing.of(generator.getX() - open.area().centerX(), generator.getZ() - open.area().centerZ());
            places.add(new Place(LandingMap.safehouse(i), from.text(), FerryBerth.SAFEHOUSE, generator));
        }
        for (FerryDestinations.Destination more : open.more()) places.add(new Place(more.name(), more.detail(), more.id(), BlockPos.ZERO));
        chosen = places.getFirst();
    }

    /** Opens the screen the server asked for. */
    public static void open(FerryPayloads.OpenFerryScreen open) {
        Minecraft.getInstance().setScreen(new FerryScreen(open));
    }

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(LandingMap.panel(width, height, title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        addRenderableWidget(LandingMap.map(panel, open.area(), () -> LandingMap.places(open.area(), open.safehouses())));

        Rect beside = LandingMap.beside(panel);
        Rect button = beside.bottom(skin.buttonHeight());
        Rect hint = beside.withoutBottom(button.height() + skin.gap()).bottom(3 * (font.lineHeight + 1));
        go = addRenderableWidget(new UiButton(button, Component.empty(), b -> go(chosen)));
        this.hint = addRenderableWidget(new TextBlock(hint));
        choose(chosen);
        Rect list = beside.withoutBottom(button.height() + hint.height() + 2 * skin.gap());
        addRenderableWidget(new ScrollList<Place>(list)
                .columns(List.of(
                        ScrollList.Column.text(Component.empty(), 2, Place::name),
                        ScrollList.Column.text(Component.empty(), 3, UiDraw.Align.RIGHT, Place::where)))
                .header(false)
                .rows(places)
                .select(chosen)
                .onSelect(this::choose)
                .onActivate(this::go));
    }

    /** The ark's own places it leaves for at once; what comes first for another is that mod's to say. */
    private void choose(Place place) {
        chosen = place;
        boolean own = place.to().equals(PodLaunches.CAMP) || place.to().equals(FerryBerth.SAFEHOUSE);
        go.setMessage(Component.translatable(own ? "apoc_ark.ferry_screen.go" : "apoc_ark.ferry_screen.choose"));
        hint.lines(own ? List.of(TextBlock.Line.of(Component.translatable("apoc_ark.ferry_screen.hint"), UiSkin.MUTED)) : List.of());
    }

    private void go(Place place) {
        PacketDistributor.sendToServer(new FerryPayloads.FerryChoice(open.desk(), place.to(), place.target()));
        onClose();
    }
}
