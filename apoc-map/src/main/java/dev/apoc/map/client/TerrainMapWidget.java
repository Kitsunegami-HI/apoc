package dev.apoc.map.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainLayer;
import dev.apoc.map.TerrainSample;
import dev.apoc.map.TerrainTile;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

/**
 * A 2D map of a dimension's terrain summary, for a mod's screen: the surface from above in map colours with hill
 * shading, an optional grid (regions), and the mod's {@link MapOverlay}s on top. Drag to pan, scroll to zoom, click to
 * pick a point ({@link #onPick}); arrow keys and +/- when focused. Parts nobody has surveyed stay dark, or with
 * {@link #estimated} show the ground worked out from the world generator, faded and hatched.
 *
 * <p>It asks the server for the shards it shows, at the level of detail the zoom needs ({@link TerrainClient}), and
 * starts by checking every tile it already has again, so a map opened later shows later terrain.
 *
 * <pre>{@code
 * TerrainMapWidget map = new TerrainMapWidget(x, y, 240, 240, surface)
 *         .grid(RegionPos.sizeBlocks())
 *         .addOverlay(MapOverlays.localPlayer())
 *         .onPick(pick -> sendLandingChoice(pick.blockX(), pick.blockZ()));
 * map.viewport().fit(region.minBlockX(), region.minBlockZ(), region.minBlockX() + size, region.minBlockZ() + size);
 * addRenderableWidget(map);
 * }</pre>
 */
public class TerrainMapWidget extends AbstractWidget implements MapView {
    static final int BACKDROP = 0xFF1B1E22;
    static final int BORDER = 0xFF0B0C0E;
    static final int GRID = 0x70FFFFFF;
    /** More than this many shards in view and the map draws only the nearest ones to the centre. */
    static final int MAX_SHARDS = 400;
    /** How many shards out from the middle it draws at most, each way: half the root of {@link #MAX_SHARDS}, rounded up. */
    static final int REACH = 10;
    /** The most shards it draws in a frame, each in up to two layers (the estimate under, the surveyed over). */
    static final int MOST_DRAWN = (2 * REACH + 1) * (2 * REACH + 1);
    /** Textures made (or remade) per frame at most; the rest show another level of detail, or nothing, until then. */
    static final int NEW_TEXTURES_PER_FRAME = 8;
    /** A press that moves less than this (GUI pixels) is a click, not a drag. */
    private static final double CLICK_SLOP = 3;

    private ResourceKey<Level> dimension;
    private final MapViewport viewport;
    private final List<MapOverlay> overlays = new ArrayList<>();
    private int gridBlocks;
    private boolean tooltips = true;
    private boolean estimated;
    @Nullable
    private Consumer<MapPick> pickListener;
    private int pressButton = -1;
    private double pressX, pressY;
    private boolean moved;

    public TerrainMapWidget(int x, int y, int width, int height, ResourceKey<Level> dimension) {
        super(x, y, width, height, Component.translatable("apoc_map.map"));
        this.dimension = dimension;
        this.viewport = new MapViewport(x, y, width, height);
        viewport.zoomRange(0.25, 16);
        TerrainClient.refresh(dimension);
    }

    @Override
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public TerrainMapWidget setDimension(ResourceKey<Level> dimension) {
        this.dimension = dimension;
        TerrainClient.refresh(dimension);
        return this;
    }

    /** Where it looks and how far out; also its zoom range and an area its centre stays in. */
    public MapViewport viewport() {
        syncRect();
        return viewport;
    }

    /** Draws lines every {@code blocks} blocks from 0,0 (such as region borders); 0 for none. */
    public TerrainMapWidget grid(int blocks) {
        gridBlocks = Math.max(0, blocks);
        return this;
    }

    /**
     * Whether ground nobody has surveyed shows as the server estimates it from the world generator (the layer the far
     * view draws to the horizon), faded towards grey, darker and hatched ({@link MapShading#estimated}), under what has
     * been surveyed. Off by default: dark there.
     */
    public TerrainMapWidget estimated(boolean show) {
        estimated = show;
        return this;
    }

    /** Whether hovering shows the block, its surface height and the overlays' lines (on by default). */
    public TerrainMapWidget tooltips(boolean show) {
        tooltips = show;
        return this;
    }

    public TerrainMapWidget addOverlay(MapOverlay overlay) {
        overlays.add(overlay);
        return this;
    }

    public TerrainMapWidget removeOverlay(MapOverlay overlay) {
        overlays.remove(overlay);
        return this;
    }

    /** Called when the player clicks a point without dragging (any mouse button). */
    public TerrainMapWidget onPick(@Nullable Consumer<MapPick> listener) {
        pickListener = listener;
        return this;
    }

    private void syncRect() {
        viewport.setRect(getX(), getY(), getWidth(), getHeight());
    }

    // --- MapView

    @Override
    public int left() {
        return getX();
    }

    @Override
    public int top() {
        return getY();
    }

    @Override
    public int right() {
        return getRight();
    }

    @Override
    public int bottom() {
        return getBottom();
    }

    @Override
    public double blocksPerPixel() {
        return viewport.blocksPerPixel();
    }

    @Override
    public double toScreenX(double blockX) {
        return viewport.toScreenX(blockX);
    }

    @Override
    public double toScreenY(double blockZ) {
        return viewport.toScreenY(blockZ);
    }

    @Override
    public double toBlockX(double screenX) {
        return viewport.toBlockX(screenX);
    }

    @Override
    public double toBlockZ(double screenY) {
        return viewport.toBlockZ(screenY);
    }

    @Override
    public Optional<TerrainSample> sampleAt(int blockX, int blockZ) {
        ShardPos pos = ShardPos.ofBlock(blockX, blockZ);
        for (int lod = 0; lod < TerrainTile.LEVELS; lod++) {
            TerrainTile tile = TerrainClient.cached(dimension, pos, lod);
            if (tile == null) continue;
            int sx = (blockX - pos.minBlockX()) / tile.step(), sz = (blockZ - pos.minBlockZ()) / tile.step();
            if (!tile.known(sx, sz)) return Optional.empty();
            return Optional.of(new TerrainSample(tile.height(sx, sz), tile.colour(sx, sz), tile.depth(sx, sz)));
        }
        return Optional.empty();
    }

    @Override
    public boolean surveyed(int blockX, int blockZ) {
        ShardPos pos = ShardPos.ofBlock(blockX, blockZ);
        for (int lod = 0; lod < TerrainTile.LEVELS; lod++) {
            TerrainTile tile = TerrainClient.cached(dimension, pos, lod);
            if (tile != null) return tile.surveyed(Math.floorDiv(blockX, 16) - pos.minChunkX(), Math.floorDiv(blockZ, 16) - pos.minChunkZ());
        }
        return false;
    }

    // --- drawing

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        syncRect();
        int x0 = getX(), y0 = getY(), x1 = getRight(), y1 = getBottom();
        g.fill(x0, y0, x1, y1, BACKDROP);
        g.enableScissor(x0, y0, x1, y1);
        drawTerrain(g);
        drawGrid(g);
        for (MapOverlay overlay : overlays) overlay.render(g, this, mouseX, mouseY, partialTick);
        g.disableScissor();
        g.renderOutline(x0 - 1, y0 - 1, getWidth() + 2, getHeight() + 2, isFocused() ? 0xFFFFFFFF : BORDER);
        if (tooltips && isHovered() && pressButton < 0) tooltip(mouseX, mouseY);
    }

    private void drawTerrain(GuiGraphics g) {
        int lod = viewport.lod(Minecraft.getInstance().getWindow().getGuiScale());
        ShardPos from = ShardPos.ofBlock((int) Math.floor(minVisibleX()), (int) Math.floor(minVisibleZ()));
        ShardPos to = ShardPos.ofBlock((int) Math.floor(maxVisibleX()), (int) Math.floor(maxVisibleZ()));
        ShardPos middle = ShardPos.ofBlock((int) Math.floor(viewport.centerX()), (int) Math.floor(viewport.centerZ()));
        int reach = REACH;
        double size = ShardPos.SIZE_BLOCKS / viewport.blocksPerPixel();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int newTextures = NEW_TEXTURES_PER_FRAME;
        for (int sz = Math.max(from.z(), middle.z() - reach); sz <= Math.min(to.z(), middle.z() + reach); sz++) {
            for (int sx = Math.max(from.x(), middle.x() - reach); sx <= Math.min(to.x(), middle.x() + reach); sx++) {
                ShardPos pos = new ShardPos(sx, sz);
                if (estimated) {
                    Estimate under = estimateTexture(pos, lod, newTextures > 0);
                    if (under != null && under.fresh()) newTextures--;
                    if (under != null) draw(g, pos, size, under.ready());
                }
                TerrainTile tile = TerrainClient.tile(dimension, pos, lod);
                if (tile == null) tile = standIn(pos, lod);
                TileTextures.Ready texture = null;
                if (tile != null) {
                    TerrainClient.Key key = new TerrainClient.Key(dimension, pos, tile.lod());
                    texture = TileTextures.ready(key, tile);
                    if (texture == null && newTextures > 0) {
                        newTextures--;
                        texture = new TileTextures.Ready(TileTextures.get(key, tile), tile.side());
                    }
                }
                if (texture == null) texture = standInTexture(pos);
                if (texture == null) continue;
                draw(g, pos, size, texture);
            }
        }
        RenderSystem.disableBlend();
    }

    /** A shard's texture, over the shard's square on screen ({@code size} GUI pixels a side). */
    private void draw(GuiGraphics g, ShardPos pos, double size, TileTextures.Ready texture) {
        int side = texture.side();
        g.pose().pushPose();
        g.pose().translate(viewport.toScreenX(pos.minBlockX()), viewport.toScreenY(pos.minBlockZ()), 0);
        g.pose().scale((float) (size / side), (float) (size / side), 1);
        g.blit(texture.id(), 0, 0, side, side, 0, 0, side, side, side, side);
        g.pose().popPose();
    }

    /** An estimated shard's texture, and whether it was made just now (counting against the frame's budget). */
    private record Estimate(TileTextures.Ready ready, boolean fresh) {}

    /**
     * The texture of the shard's estimated ground at the level of detail drawn (it is never estimated finer than
     * {@link TerrainClient#ESTIMATED_FINEST}), made now if {@code make}; else any made at another level, coarser first,
     * while that one is on its way.
     */
    @Nullable
    private Estimate estimateTexture(ShardPos pos, int lod, boolean make) {
        int level = Math.max(lod, TerrainClient.ESTIMATED_FINEST);
        TerrainTile tile = TerrainClient.estimate(dimension, pos, level);
        if (tile != null) {
            TerrainClient.Key key = new TerrainClient.Key(dimension, pos, tile.lod(), TerrainLayer.ESTIMATED);
            TileTextures.Ready ready = TileTextures.ready(key, tile);
            if (ready != null) return new Estimate(ready, false);
            if (make) return new Estimate(new TileTextures.Ready(TileTextures.get(key, tile), tile.side()), true);
        }
        for (int l = TerrainTile.LEVELS - 1; l >= TerrainClient.ESTIMATED_FINEST; l--) {
            TileTextures.Ready ready = TileTextures.any(new TerrainClient.Key(dimension, pos, l, TerrainLayer.ESTIMATED));
            if (ready != null) return new Estimate(ready, false);
        }
        return null;
    }

    /** Any texture already made for a shard, at whatever level and version, coarser first. */
    @Nullable
    private TileTextures.Ready standInTexture(ShardPos pos) {
        for (int l = TerrainTile.LEVELS - 1; l >= 0; l--) {
            TileTextures.Ready ready = TileTextures.any(new TerrainClient.Key(dimension, pos, l));
            if (ready != null) return ready;
        }
        return null;
    }

    /** While a tile is on its way: the same shard at another level of detail already here, coarser first. */
    @Nullable
    private TerrainTile standIn(ShardPos pos, int lod) {
        for (int l = lod + 1; l < TerrainTile.LEVELS; l++) {
            TerrainTile t = TerrainClient.cached(dimension, pos, l);
            if (t != null) return t;
        }
        for (int l = lod - 1; l >= 0; l--) {
            TerrainTile t = TerrainClient.cached(dimension, pos, l);
            if (t != null) return t;
        }
        return null;
    }

    private void drawGrid(GuiGraphics g) {
        if (gridBlocks <= 0 || gridBlocks / viewport.blocksPerPixel() < 6) return;
        int x0 = getX(), y0 = getY(), x1 = getRight(), y1 = getBottom();
        for (long k = (long) Math.ceil(minVisibleX() / gridBlocks); k * gridBlocks <= maxVisibleX(); k++) {
            int sx = (int) Math.round(viewport.toScreenX(k * gridBlocks));
            g.fill(sx, y0, sx + 1, y1, GRID);
        }
        for (long k = (long) Math.ceil(minVisibleZ() / gridBlocks); k * gridBlocks <= maxVisibleZ(); k++) {
            int sy = (int) Math.round(viewport.toScreenY(k * gridBlocks));
            g.fill(x0, sy, x1, sy + 1, GRID);
        }
    }

    private void tooltip(int mouseX, int mouseY) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null) return;
        int bx = blockXAt(mouseX), bz = blockZAt(mouseY);
        List<Component> lines = new ArrayList<>();
        Optional<TerrainSample> sample = sampleAt(bx, bz);
        lines.add(sample.isPresent()
                ? Component.translatable("apoc_map.map.at_height", bx, bz, sample.get().height())
                : Component.translatable("apoc_map.map.at", bx, bz));
        if (!surveyed(bx, bz)) lines.add(Component.translatable("apoc_map.map.unsurveyed"));
        for (MapOverlay overlay : overlays) lines.addAll(overlay.tooltip(this, mouseX, mouseY));
        List<FormattedCharSequence> text = new ArrayList<>(lines.size());
        for (Component line : lines) text.add(line.getVisualOrderText());
        screen.setTooltipForNextRenderPass(text);
    }

    // --- input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || !isMouseOver(mouseX, mouseY)) return false;
        syncRect();
        for (MapOverlay overlay : overlays) {
            if (overlay.mouseClicked(this, mouseX, mouseY, button)) return true;
        }
        pressButton = button;
        pressX = mouseX;
        pressY = mouseY;
        moved = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != pressButton) return false;
        if (!moved && Math.hypot(mouseX - pressX, mouseY - pressY) > CLICK_SLOP) moved = true;
        if (moved) viewport.pan(dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != pressButton) return false;
        pressButton = -1;
        if (!moved && pickListener != null && isMouseOver(mouseX, mouseY)) {
            int bx = blockXAt(mouseX), bz = blockZAt(mouseY);
            pickListener.accept(new MapPick(dimension, bx, bz, button, surveyed(bx, bz), sampleAt(bx, bz)));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!visible || !isMouseOver(mouseX, mouseY) || scrollY == 0) return false;
        syncRect();
        viewport.zoomAt(mouseX, mouseY, Math.pow(2, -scrollY * 0.5));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isFocused()) return false;
        double step = 24;
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> viewport.pan(step, 0);
            case GLFW.GLFW_KEY_RIGHT -> viewport.pan(-step, 0);
            case GLFW.GLFW_KEY_UP -> viewport.pan(0, step);
            case GLFW.GLFW_KEY_DOWN -> viewport.pan(0, -step);
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> viewport.zoom(viewport.blocksPerPixel() / 2);
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> viewport.zoom(viewport.blocksPerPixel() * 2);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
