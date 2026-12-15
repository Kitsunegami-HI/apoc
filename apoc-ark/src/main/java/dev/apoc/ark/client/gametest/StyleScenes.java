package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the ark-style building blocks (design doc, "方舟风格") in a show piece
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=style}), in a flat world: a wall of ivory panels with pillars, bands,
 * light panels and an arched window, a floor of tiles with a gold-inlaid border and a compass in the middle, railings,
 * lamps, steps, a graphite plinth and a hazard strip. From the front, from the side, the window close, the floor from
 * above, and the front at night. Pictures go to {@code screenshots/apoc-ark-style_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class StyleScenes {
    static final String MODE = "style";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LOADING, BUILT, FRONT, SIDE, WINDOW, FLOOR, NIGHT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static volatile @Nullable BlockPos origin;

    private StyleScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen && ticks > 5 && MC.getOverlay() == null) {
                    MC.getWindow().setWindowed(1600, 900);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-style", false);
                    next(Stage.LOADING);
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(StyleScenes::build);
                next(Stage.BUILT);
            }
            case BUILT -> {
                if (origin == null || ticks < 60) return;
                onServer(p -> look(p, 0, 2.2, 13, 180, 8));
                next(Stage.FRONT);
            }
            case FRONT -> shoot("front", 60, p -> look(p, -8.5, 2.4, 9.5, 225, 10), Stage.SIDE);
            case SIDE -> shoot("side", 40, p -> look(p, 0, 3.2, 4.2, 180, -12), Stage.WINDOW);
            case WINDOW -> shoot("window", 40, p -> look(p, 0, 10, 12, 180, 48), Stage.FLOOR);
            case FLOOR -> shoot("floor", 40, p -> {
                p.server.overworld().setDayTime(18000);
                look(p, 0, 2.2, 13, 180, 8);
            }, Stage.NIGHT);
            case NIGHT -> {
                if (ticks == 60) onServer(p -> {
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    look(p, 0, 2.2, 13, 180, 8);
                });
                if (ticks < 80) return;
                grab("night");
                next(Stage.DONE);
                MC.execute(() -> {
                    LOG.info("apoc-ark style scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                });
            }
            default -> {}
        }
    }

    private static void shoot(String shot, int wait, Consumer<ServerPlayer> then, Stage to) {
        if (ticks < wait) return;
        grab(shot);
        onServer(then);
        next(to);
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-ark style scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-ark-style_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-ark style scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Puts the player {@code dx, dy, dz} from the show piece's origin, looking {@code yaw, pitch}. */
    private static void look(ServerPlayer p, double dx, double dy, double dz, float yaw, float pitch) {
        BlockPos o = origin;
        // Into the overworld whatever took it elsewhere (the ark may fetch a player at night).
        p.teleportTo(p.server.overworld(), o.getX() + 0.5 + dx, o.getY() + dy - 1.62, o.getZ() + 0.5 + dz, yaw, pitch);
    }

    private static BlockState block(String id) {
        Block b = BuiltInRegistries.BLOCK.get(ApocArk.id(id));
        if (b == Blocks.AIR) throw new IllegalStateException("no block apoc_ark:" + id);
        return b.defaultBlockState();
    }

    private static BlockState facing(String id, Direction d) {
        BlockState s = block(id);
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return s.setValue(BlockStateProperties.HORIZONTAL_FACING, d);
        if (s.hasProperty(BlockStateProperties.FACING)) return s.setValue(BlockStateProperties.FACING, d);
        return s;
    }

    /**
     * The show piece, its origin (the middle of the wall's foot) 400 blocks off the spawn: the wall runs east
     * and west, the floor before it to the south, where the camera stands.
     */
    private static void build(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        // Well away from the spawn, where the ark puts its camp under it at night.
        BlockPos o = p.blockPosition().offset(400, 0, 400);
        origin = o;
        // Clear the air, lay the ground.
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-12, 0, -3), o.offset(12, 12, 16))) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-12, -1, -3), o.offset(12, -1, 16))) level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        // The floor: tiles, a gold-inlaid border with corners, a compass in the middle, polished stone along the wall.
        for (int x = -9; x <= 9; x++) {
            for (int z = 1; z <= 12; z++) {
                BlockPos at = o.offset(x, -1, z);
                BlockState s = block("ark_stone_tiles");
                boolean edgeX = x == -6 || x == 6, edgeZ = z == 4 || z == 10;
                boolean inX = x >= -6 && x <= 6, inZ = z >= 4 && z <= 10;
                // A frame of gold round the middle: the line runs along each tile's outer side, the corners turn it.
                if (edgeX && edgeZ) {
                    s = facing("ark_stone_tiles_corner", x < 0 ? (z == 4 ? Direction.WEST : Direction.SOUTH) : (z == 4 ? Direction.NORTH : Direction.EAST));
                } else if (edgeX && inZ) {
                    s = facing("ark_stone_tiles_inlaid", x < 0 ? Direction.SOUTH : Direction.NORTH);
                } else if (edgeZ && inX) {
                    s = facing("ark_stone_tiles_inlaid", z == 4 ? Direction.WEST : Direction.EAST);
                }
                if (z == 1) s = block("ark_polished_stone");
                if (x == 0 && z == 7) s = block("ark_compass_tiles");
                level.setBlock(at, s, 2);
            }
        }
        // A hazard strip and a graphite plinth to one side.
        for (int z = 2; z <= 6; z++) level.setBlock(o.offset(11, -1, z), block("ark_hazard_floor"), 2);
        level.setBlock(o.offset(10, 0, 3), block("ark_graphite_frame"), 2);
        level.setBlock(o.offset(10, 1, 3), block("ark_polished_stone_slab"), 2);
        // The wall: a trimmed skirting, panels, a rune band, a trimmed top, a cornice of upside-down stairs.
        for (int x = -9; x <= 9; x++) {
            for (int y = 0; y <= 6; y++) {
                BlockState s = switch (y) {
                    case 0, 5 -> block("ark_ivory_panel_trimmed");
                    case 2 -> Math.abs(x) >= 4 ? block("ark_rune_panel") : block("ark_ivory_panel");
                    case 6 -> block("ark_ivory_panel_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                            .setValue(BlockStateProperties.HALF, Half.TOP);
                    default -> block("ark_ivory_panel");
                };
                level.setBlock(o.offset(x, y, 0), s, 2);
            }
        }
        // Pillars on graphite plinths, standing out of the wall.
        for (int x : new int[] {-8, -3, 3, 8}) {
            level.setBlock(o.offset(x, 0, 1), block("ark_graphite_frame"), 2);
            for (int y = 1; y <= 5; y++) level.setBlock(o.offset(x, y, 1), block("ark_pillar"), 2);
        }
        // The arched window: three wide, three high, the arch over it; a sill of slabs under it.
        for (int x = -1; x <= 1; x++) {
            for (int y = 1; y <= 3; y++) level.setBlock(o.offset(x, y, 0), block("ark_glass"), 2);
            level.setBlock(o.offset(x, 0, 1), block("ark_ivory_panel_slab").setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), 2);
        }
        level.setBlock(o.offset(-1, 4, 0), facing("ark_arch_shoulder", Direction.SOUTH), 2);
        level.setBlock(o.offset(0, 4, 0), facing("ark_arch_keystone", Direction.SOUTH), 2);
        level.setBlock(o.offset(1, 4, 0), facing("ark_arch_shoulder", Direction.NORTH), 2);
        // Glass panes in the side bays, light panels over them.
        for (int x : new int[] {-6, 6}) {
            for (int y = 1; y <= 3; y++) level.setBlock(o.offset(x, y, 0), block("ark_glass_pane"), 3);
            level.setBlock(o.offset(x, 4, 1), facing("ark_light_panel", Direction.SOUTH), 2);
        }
        // Railings before the wall, a gap in the middle with a lamp each side; steps up to the compass.
        for (int x = -9; x <= 9; x++) if (Math.abs(x) >= 3) level.setBlock(o.offset(x, 0, 3), block("ark_railing"), 3);
        level.setBlock(o.offset(-2, 0, 3), block("ark_lamp"), 2);
        level.setBlock(o.offset(2, 0, 3), block("ark_lamp"), 2);
        for (int x = -1; x <= 1; x++) {
            level.setBlock(o.offset(x, 0, 12), block("ark_stone_tiles_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 2);
            level.setBlock(o.offset(x + 4, 0, 12), block("ark_ivory_panel_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 2);
            level.setBlock(o.offset(x - 4, 0, 12), block("ark_stone_tiles_slab"), 2);
        }
        // Light on the railings' connections: set again so each sees its neighbours.
        for (int x = -9; x <= 9; x++) {
            BlockPos at = o.offset(x, 0, 3);
            BlockState s = level.getBlockState(at);
            if (!s.isAir()) level.setBlock(at, Block.updateFromNeighbourShapes(s, level, at), 3);
            for (int y = 1; y <= 3; y++) {
                for (int side : new int[] {-6, 6}) {
                    BlockPos pane = o.offset(side, y, 0);
                    level.setBlock(pane, Block.updateFromNeighbourShapes(level.getBlockState(pane), level, pane), 3);
                }
            }
        }
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        look(p, 0, 2.2, 13, 180, 8);
    }
}
