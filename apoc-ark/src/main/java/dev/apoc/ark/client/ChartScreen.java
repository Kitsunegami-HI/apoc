package dev.apoc.ark.client;

import dev.apoc.ark.chart.ChartPayloads;
import dev.apoc.ark.chart.ChartStructures;
import dev.apoc.ark.client.voyage.VoyageClient;
import dev.apoc.ark.client.voyage.VoyageHud;
import dev.apoc.ark.landing.Bearing;
import dev.apoc.ark.voyage.Fuel;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.VoyageVote;
import dev.apoc.map.client.MapOverlay;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.MapPick;
import dev.apoc.map.client.MapView;
import dev.apoc.map.client.TerrainMapWidget;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The chart (design doc: ark, voyages: the chart): the map of the regions round the ark ({@code [voyage] chartRadius}
 * each way), each one's biome, how much of it has been surveyed, the structures and towns on surveyed ground, and with apoc-raid
 * its tier and miasma (all on hovering); who is down on the surface and where corpses lie, on the map and in the list.
 * Beside it the tank, the vote running or how long the ark still stays, and for the region picked how far it is, how
 * long the flight takes and what it burns. Proposing and voting are buttons; the server checks again, so what the
 * client knows is only a guide. It asks the server how things stand every second.
 */
public final class ChartScreen extends UiScreen {
    private static final int WIDTH = 480, HEIGHT = 300, BESIDE = 150, ASK_EVERY = 20;
    private static final int ARK = 0xFFE8F4FF, DESTINATION = 0xFFFFB040, PERSON = 0xFF60B0FF, CORPSE = 0xFFE04040, STRUCTURE = 0xFFC8A0FF, TOWN = 0xFFFFE890;
    private static final int RANGE = 0xFFE8F4FF, HOME = 0x5060B0FF, PICKED = 0x50FFFFFF, VOTED = 0x60FFB040, OUT = 0x90000000;

    /** A line of the list beside the map: someone on the surface, or a corpse. */
    private record Row(Component name, Component where) {}

    private final ChartPayloads.OpenChart chart;
    private final Map<Long, ChartPayloads.Region> regions = new HashMap<>();
    private ChartPayloads.ChartStatus status;
    private @Nullable ChartPayloads.Region picked;
    private int ticks;
    /** The tick ({@link #ticks}) the chart was last asked for again, the ark having moved since it was drawn. */
    private int redrawAsked = Integer.MIN_VALUE / 2;
    /** Ticks before asking for the chart again when none has come: the server may not have answered (out of reach). */
    private static final int REDRAW_AGAIN = 60;
    private @Nullable TextBlock state, details;
    private @Nullable ScrollList<Row> people;
    private @Nullable UiButton propose, yes, no;

    private ChartScreen(ChartPayloads.OpenChart chart) {
        super(Component.translatable("block.apoc_ark.chart_table"));
        this.chart = chart;
        for (ChartPayloads.Region r : chart.regions()) regions.put(key(r.x(), r.z()), r);
        this.status = new ChartPayloads.ChartStatus(chart.table(), chart.surface(), chart.anchorX(), chart.anchorZ(), 0, 0, 0, Optional.empty(), false,
                List.of(), List.of(), 0, 1, 0, 16);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /** Opens the chart the server sent. */
    public static void open(ChartPayloads.OpenChart chart) {
        ChartScreen was = Minecraft.getInstance().screen instanceof ChartScreen open && open.chart.table().equals(chart.table()) ? open : null;
        // Sent again for a screen that asked: if that screen has been closed meanwhile, nothing opens.
        if (chart.redraw() && was == null) return;
        ChartScreen opened = new ChartScreen(chart);
        // Drawn afresh round a new anchor: the region picked stays picked if it is still on the chart.
        if (was != null && was.picked != null) opened.picked = opened.regions.get(key(was.picked.x(), was.picked.z()));
        Minecraft.getInstance().setScreen(opened);
    }

    /** How things stand, for the chart open at that table. */
    public static void receive(ChartPayloads.ChartStatus status) {
        if (Minecraft.getInstance().screen instanceof ChartScreen screen && screen.chart.table().equals(status.table())) {
            screen.status = status;
            // The ark has moored somewhere else (or the surface changed) since the chart was drawn: it is drawn again.
            boolean moved = !status.dimension().equals(screen.chart.surface()) || status.anchorX() != screen.chart.anchorX()
                    || status.anchorZ() != screen.chart.anchorZ();
            if (moved && screen.ticks - screen.redrawAsked >= REDRAW_AGAIN) {
                screen.redrawAsked = screen.ticks;
                PacketDistributor.sendToServer(new ChartPayloads.Ask(screen.chart.table(), true));
            }
            screen.show();
        }
    }

    // ---- The regions.

    private int homeX() {
        return Math.floorDiv(chart.anchorX(), chart.regionBlocks());
    }

    private int homeZ() {
        return Math.floorDiv(chart.anchorZ(), chart.regionBlocks());
    }

    private @Nullable ChartPayloads.Region regionAt(double blockX, double blockZ) {
        int size = chart.regionBlocks();
        return regions.get(key((int) Math.floor(blockX / size), (int) Math.floor(blockZ / size)));
    }

    private int middleX(ChartPayloads.Region r) {
        return r.x() * chart.regionBlocks() + chart.regionBlocks() / 2;
    }

    private int middleZ(ChartPayloads.Region r) {
        return r.z() * chart.regionBlocks() + chart.regionBlocks() / 2;
    }

    private double distance(ChartPayloads.Region r) {
        return Math.hypot(middleX(r) - chart.anchorX(), middleZ(r) - chart.anchorZ());
    }

    private int cost(ChartPayloads.Region r) {
        return Fuel.cost(distance(r), chart.regionBlocks(), status.fuelPerRegion());
    }

    /** From setting off to mooring, if the ground there is ready on arrival. */
    private long flightTicks(ChartPayloads.Region r) {
        VoyagePlan plan = VoyagePlan.of(chart.surface(), chart.anchorX(), chart.anchorZ(), middleX(r), middleZ(r), 0, 0, status.speed(),
                status.minFlightTicks(), status.holdRadius());
        return (long) Math.ceil(plan.holdFrom()) + plan.spiralTicks();
    }

    /** Why the picked region cannot be proposed now, as far as the client can tell; null if it can. */
    private @Nullable Component refusal() {
        if (status.underWay()) return Component.translatable("apoc_ark.voyage.already");
        if (status.vote().isPresent()) return Component.translatable("apoc_ark.vote.running");
        if (status.stayLeft() > 0) return Component.translatable("apoc_ark.vote.staying", clock(status.stayLeft()));
        if (picked == null) return Component.translatable("apoc_ark.chart.pick");
        return refusal(picked);
    }

    /** Why {@code r} itself cannot be proposed: the ark is there, or the tank cannot pay for it. Null if it can. */
    private @Nullable Component refusal(ChartPayloads.Region r) {
        if (r.x() == homeX() && r.z() == homeZ()) return Component.translatable("apoc_ark.voyage.already_there");
        int cost = cost(r);
        if (cost > status.fuel()) return Component.translatable("apoc_ark.vote.no_fuel", cost, status.fuel());
        return null;
    }

    private static Component biome(ResourceLocation biome) {
        return Component.translatableWithFallback("biome." + biome.getNamespace() + "." + biome.getPath(), biome.getPath());
    }

    private static Component structure(ResourceLocation structure) {
        return Component.translatableWithFallback("apoc_ark.structure." + structure.getNamespace() + "." + structure.getPath(), structure.getPath());
    }

    private static String clock(long ticks) {
        long seconds = (ticks + 19) / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    // ---- The screen.

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        int size = Math.max(64, Math.min(body.height(), body.width() - skin.gap() - BESIDE));
        addRenderableWidget(map(body.x(), body.y(), size));

        Rect beside = body.withoutLeft(size + skin.gap());
        Rect buttons = beside.bottom(skin.buttonHeight());
        propose = addRenderableWidget(new UiButton(buttons, Component.translatable("apoc_ark.chart.propose"), b -> {
            if (picked != null) PacketDistributor.sendToServer(new ChartPayloads.Propose(chart.table(), picked.x(), picked.z()));
        }));
        int half = (buttons.width() - skin.gap()) / 2;
        yes = addRenderableWidget(new UiButton(buttons.left(half), Component.translatable("apoc_ark.chart.vote_yes"),
                b -> ballot(true)));
        no = addRenderableWidget(new UiButton(buttons.right(half), Component.translatable("apoc_ark.chart.vote_no"),
                b -> ballot(false)));
        Rect rest = beside.withoutBottom(buttons.height() + skin.gap());
        int line = font.lineHeight + 1;
        Rect top = rest.top(Math.min(rest.height() * 2 / 5, 7 * line));
        state = addRenderableWidget(new TextBlock(top));
        Rect below = rest.withoutTop(top.height() + skin.gap());
        Rect list = below.bottom(Math.min(below.height() / 2, 3 * skin.rowHeight()));
        details = addRenderableWidget(new TextBlock(below.withoutBottom(list.height() + skin.gap())));
        people = addRenderableWidget(new ScrollList<Row>(list)
                .columns(List.of(
                        ScrollList.Column.text(Component.empty(), 4, Row::name),
                        ScrollList.Column.text(Component.empty(), 5, UiDraw.Align.RIGHT, Row::where)))
                .header(false)
                .emptyText(Component.translatable("apoc_ark.chart.nobody_down")));
        show();
    }

    private TerrainMapWidget map(int x, int y, int size) {
        int r = chart.radius(), side = chart.regionBlocks();
        int minX = (homeX() - r) * side, minZ = (homeZ() - r) * side, maxX = (homeX() + r + 1) * side, maxZ = (homeZ() + r + 1) * side;
        // Beyond what is surveyed, the ground as the world generator has it, faded and hatched: the chart reaches far.
        TerrainMapWidget map = new TerrainMapWidget(x, y, size, size, chart.surface())
                .estimated(true)
                .grid(side)
                .addOverlay(new Cells())
                .addOverlay(MapOverlays.outline(minX, minZ, maxX - 1, maxZ - 1, RANGE))
                .addOverlay(MapOverlays.markers(this::markers))
                .onPick(this::pick);
        double across = maxX - minX;
        map.viewport().zoomRange(0.25, Math.max(16, across / size * 1.25));
        map.viewport().fit(minX, minZ, maxX, maxZ);
        map.viewport().bound(minX, minZ, maxX, maxZ);
        return map;
    }

    /** The regions' tints: the ark's, the one picked, the one voted on; dark past the chart's reach. Their details on hovering. */
    private final class Cells implements MapOverlay {
        @Override
        public void render(GuiGraphics g, MapView view, int mouseX, int mouseY, float partialTick) {
            int side = chart.regionBlocks();
            int fromX = (int) Math.floor(view.minVisibleX() / side), toX = (int) Math.floor(view.maxVisibleX() / side);
            int fromZ = (int) Math.floor(view.minVisibleZ() / side), toZ = (int) Math.floor(view.maxVisibleZ() / side);
            // The region voted on, or the one the ark is bound for.
            VoyagePlan plan = VoyageClient.plan();
            int votedX = status.vote().map(ChartPayloads.VoteView::regionX).orElse(plan == null ? Integer.MIN_VALUE : Math.floorDiv(plan.toX(), side));
            int votedZ = status.vote().map(ChartPayloads.VoteView::regionZ).orElse(plan == null ? Integer.MIN_VALUE : Math.floorDiv(plan.toZ(), side));
            for (int cz = fromZ; cz <= toZ; cz++) {
                for (int cx = fromX; cx <= toX; cx++) {
                    int argb = !regions.containsKey(key(cx, cz)) ? OUT
                            : cx == votedX && cz == votedZ ? VOTED
                            : picked != null && picked.x() == cx && picked.z() == cz ? PICKED
                            : cx == homeX() && cz == homeZ() ? HOME : 0;
                    if (argb == 0) continue;
                    g.fill((int) Math.round(view.toScreenX((double) cx * side)), (int) Math.round(view.toScreenY((double) cz * side)),
                            (int) Math.round(view.toScreenX((double) (cx + 1) * side)), (int) Math.round(view.toScreenY((double) (cz + 1) * side)), argb);
                }
            }
        }

        @Override
        public List<Component> tooltip(MapView view, int mouseX, int mouseY) {
            ChartPayloads.Region r = regionAt(view.toBlockX(mouseX), view.toBlockZ(mouseY));
            if (r == null) return List.of();
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("apoc_ark.chart.region", r.x(), r.z(), biome(r.biome())));
            // The map says itself where nothing has been surveyed.
            if (r.surveyed() > 0) lines.add(surveyed(r));
            if (chart.raid() && r.tier() > 0) lines.add(Component.translatable("apoc_ark.chart.tier", r.tier(), Math.round(r.miasma())));
            if (!r.towns().isEmpty()) lines.add(towns(r));
            if (!r.structures().isEmpty()) lines.add(Component.translatable("apoc_ark.chart.structures_count", r.structures().size()));
            return lines;
        }
    }

    private static Component towns(ChartPayloads.Region r) {
        MutableComponent names = Component.empty();
        for (ChartPayloads.Town t : r.towns()) {
            if (!names.getSiblings().isEmpty()) names.append(Component.translatable("apoc_ark.chart.list_separator"));
            names.append(t.name());
        }
        return Component.translatable("apoc_ark.chart.towns", names);
    }

    private static Component surveyed(ChartPayloads.Region r) {
        return r.surveyed() > 0 ? Component.translatable("apoc_ark.chart.surveyed", r.surveyed()) : Component.translatable("apoc_ark.chart.unsurveyed");
    }

    private List<MapOverlays.Marker> markers() {
        List<MapOverlays.Marker> all = new ArrayList<>();
        for (ChartPayloads.Region r : chart.regions()) {
            for (ChartStructures.Mark m : r.structures()) all.add(new MapOverlays.Marker(m.x() + 0.5, m.z() + 0.5, STRUCTURE, structure(m.structure())));
            for (ChartPayloads.Town t : r.towns()) all.add(new MapOverlays.Marker(t.x() + 0.5, t.z() + 0.5, TOWN, t.name()));
        }
        for (ChartPayloads.Person p : status.corpses()) {
            all.add(new MapOverlays.Marker(p.x() + 0.5, p.z() + 0.5, CORPSE, Component.translatable("apoc_ark.chart.corpse", p.name())));
        }
        for (ChartPayloads.Person p : status.surface()) all.add(new MapOverlays.Marker(p.x() + 0.5, p.z() + 0.5, PERSON, Component.literal(p.name())));
        VoyagePlan plan = VoyageClient.plan();
        if (plan != null) all.add(new MapOverlays.Marker(plan.toX() + 0.5, plan.toZ() + 0.5, DESTINATION, Component.translatable("apoc_ark.chart.bound_for")));
        status.vote().ifPresent(v -> all.add(new MapOverlays.Marker(v.toX() + 0.5, v.toZ() + 0.5, DESTINATION, Component.translatable("apoc_ark.chart.voted_on"))));
        all.add(new MapOverlays.Marker(chart.anchorX() + 0.5, chart.anchorZ() + 0.5, ARK, Component.translatable("apoc_ark.chart.ark")));
        return all;
    }

    private void pick(MapPick pick) {
        ChartPayloads.Region r = regionAt(pick.blockX(), pick.blockZ());
        // Only a region on the chart: one off it (the ark moved, the chart not yet drawn again) is not picked.
        if (r != null) picked = r;
        show();
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % ASK_EVERY == 0) PacketDistributor.sendToServer(new ChartPayloads.Ask(chart.table(), false));
    }

    /** A ballot in the vote shown: should another have started meanwhile, the server does not count it there. */
    private void ballot(boolean yes) {
        status.vote().ifPresent(v -> PacketDistributor.sendToServer(new ChartPayloads.Ballot(chart.table(), v.number(), yes)));
    }

    /** Shows how things stand beside the map, and on the buttons. */
    private void show() {
        if (state == null || details == null || people == null || propose == null || yes == null || no == null) return;
        state.lines(stateLines());
        details.lines(detailLines());
        List<Row> rows = new ArrayList<>();
        for (ChartPayloads.Person p : status.surface()) rows.add(new Row(Component.translatable("apoc_ark.chart.person", p.name()), where(p)));
        for (ChartPayloads.Person p : status.corpses()) rows.add(new Row(Component.translatable("apoc_ark.chart.corpse", p.name()), where(p)));
        people.rows(rows);
        boolean voting = status.vote().isPresent();
        propose.visible = !voting;
        yes.visible = no.visible = voting;
        propose.enabledUnless(refusal());
    }

    /** Which way and how far from the ark, short: "north-west · 215 m". */
    private Component where(ChartPayloads.Person p) {
        Bearing b = Bearing.of(p.x() - chart.anchorX(), p.z() - chart.anchorZ());
        return Component.translatable("apoc_ark.chart.where", b.direction(), VoyageHud.distance(b.blocks()));
    }

    private List<TextBlock.Line> stateLines() {
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.fuel", status.fuel(), status.fuelPerRegion())));
        VoyagePlan plan = VoyageClient.plan();
        if (status.vote().isPresent()) {
            ChartPayloads.VoteView v = status.vote().get();
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.vote", v.proposer(), v.regionX(), v.regionZ(), v.fuel()), UiSkin.TITLE));
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.vote_count", v.yes().size(), v.online(), VoyageVote.needed(v.online()), clock(v.ticksLeft()))));
            lines.add(TextBlock.Line.of(Component.translatable(v.mine() > 0 ? "apoc_ark.chart.vote_mine_yes" : v.mine() < 0 ? "apoc_ark.chart.vote_mine_no"
                    : "apoc_ark.chart.vote_mine_none"), v.mine() == 0 ? UiSkin.WARNING : UiSkin.MUTED));
        } else if (status.underWay() && plan != null) {
            double now = VoyageClient.time();
            Component line = plan.phase(now) == VoyagePlan.Phase.DEPARTING
                    ? Component.translatable("apoc_ark.chart.departing", clock((long) Math.ceil(plan.departs() - now)), plan.toX(), plan.toZ())
                    : Component.translatable("apoc_ark.chart.under_way", plan.toX(), plan.toZ());
            lines.add(TextBlock.Line.of(line, UiSkin.WARNING));
        } else if (status.underWay()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.voyage.already"), UiSkin.WARNING));
        } else if (status.stayLeft() > 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.staying", clock(status.stayLeft())), UiSkin.MUTED));
        } else {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.free"), UiSkin.MUTED));
        }
        return lines;
    }

    private List<TextBlock.Line> detailLines() {
        List<TextBlock.Line> lines = new ArrayList<>();
        ChartPayloads.Region r = picked;
        if (r == null) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.pick"), UiSkin.MUTED));
            return lines;
        }
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.region", r.x(), r.z(), biome(r.biome())), UiSkin.TITLE));
        lines.add(TextBlock.Line.of(surveyed(r), r.surveyed() > 0 ? UiSkin.BODY : UiSkin.MUTED));
        if (chart.raid() && r.tier() > 0) lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.tier", r.tier(), Math.round(r.miasma()))));
        if (!r.towns().isEmpty()) lines.add(TextBlock.Line.of(towns(r)));
        if (!r.structures().isEmpty()) {
            Map<ResourceLocation, Integer> counts = new LinkedHashMap<>();
            for (ChartStructures.Mark m : r.structures()) counts.merge(m.structure(), 1, Integer::sum);
            MutableComponent names = Component.empty();
            for (Map.Entry<ResourceLocation, Integer> e : counts.entrySet()) {
                if (!names.getSiblings().isEmpty()) names.append(Component.translatable("apoc_ark.chart.list_separator"));
                names.append(e.getValue() > 1 ? Component.translatable("apoc_ark.chart.structure_times", structure(e.getKey()), e.getValue()) : structure(e.getKey()));
            }
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.structures", names)));
        }
        if (r.x() == homeX() && r.z() == homeZ()) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.here"), UiSkin.MUTED));
            return lines;
        }
        lines.add(TextBlock.Line.gap());
        Bearing bearing = Bearing.of(middleX(r) - chart.anchorX(), middleZ(r) - chart.anchorZ());
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.chart.trip", bearing.text(), clock(flightTicks(r)), cost(r))));
        Component refusal = refusal(r);
        if (refusal != null) lines.add(TextBlock.Line.of(refusal, UiSkin.WARNING));
        return lines;
    }
}
