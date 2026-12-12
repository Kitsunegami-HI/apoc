package dev.apoc.facility.client.gametest;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.fx.client.view.Views;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

/**
 * Development only, with {@code -PfacilityScenes=lamplight}: the lamps as a player meets them, at night and in the dark
 * apoc-optics brings. A broken beacon by a doorway a floodlight lights, by eye and through goggles (apoc-fx's view
 * {@code apoc_fx:quad}, which apoc-optics' goggles of that name show), each with no beacon, with its flicker held at its
 * lowest (while no lamp flickers {@link LocalLights#hold} does nothing, and that picture is as it goes), and as it goes;
 * then a searchlight's beam while the player walks on the ground, and once they stand. Logs how bright the doorway is
 * from frame to frame, and how much of each picture the beam is while walking and while standing.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class LamplightScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "lamplight".equals(System.getProperty("apoc.facility.scenes"));
    private static final int GROUND = -60;
    private static final int SETTLE = 60, WATCH = 240;
    private static final BlockPos BEACON = new BlockPos(3, GROUND + 2, -1), FLOODLIGHT = new BlockPos(0, GROUND, -2);
    private static final Vec3 DOOR_EYE = new Vec3(3.5, GROUND + 1.6, -8), DOOR_AT = new Vec3(3.5, GROUND + 1.2, 0);
    private static final BlockPos SEARCHLIGHT = new BlockPos(100, GROUND + 8, 0);
    private static final Vec3 WALK_FROM = new Vec3(90.5, GROUND, -16.5), WALK_AT = new Vec3(114, GROUND + 9, 0);
    /** Ticks of walking at which a picture is taken; then it stops, and once it has stood this long, one more. */
    private static final int[] WALK_SHOTS = {10, 16, 22, 28, 34, 40};
    private static final int WALKED = 44, STOOD = 40;

    /**
     * {@code beacon}: its state, off for none (an emergency beacon that is off is no lamp at all); {@code held}: the flicker
     * held there, or -1; {@code watched}: measured for {@link #WATCH} ticks as it goes, or else for the last twenty.
     */
    private record Door(String name, PowerState beacon, float held, boolean goggles, boolean watched) {}

    private static final List<Door> DOORS = List.of(
            new Door("door_none", PowerState.OFF, -1, false, false),
            new Door("door_low", PowerState.BROKEN, 0.05f, false, false),
            new Door("door", PowerState.BROKEN, -1, false, true),
            new Door("goggles_none", PowerState.OFF, -1, true, false),
            new Door("goggles_low", PowerState.BROKEN, 0.05f, true, false),
            new Door("goggles", PowerState.BROKEN, -1, true, true));

    private enum Stage { TITLE, LOADING, DOORS, WALK, DONE }

    private static Stage stage = Stage.TITLE;
    private static int t, door = -1;
    /** What is measured each frame: how bright, 0–255, the middle of the picture; or how many of its pixels are the beam's. */
    private static final List<Double> measured = new ArrayList<>(), walking = new ArrayList<>(), standing = new ArrayList<>();
    private static boolean measuring, walk, stood;
    private static ByteBuffer pixels;

    private LamplightScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        t++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 720);
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-lamplight");
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
                    t = 0;
                    return;
                }
                if (t == 1) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    mc.options.bobView().set(true);
                    // As apoc-optics has it: the night is dark.
                    Views.darkness(true);
                    onServer(server -> build(server.overworld()));
                }
                if (t >= 60) {
                    stage = Stage.DOORS;
                    toDoor(0);
                }
            }
            case DOORS -> doorTick(mc);
            case WALK -> walkTick(mc);
            case DONE -> {
                if (t == 40) mc.stop();
            }
        }
    }

    private static void doorTick(Minecraft mc) {
        Door d = DOORS.get(door);
        look(mc, DOOR_EYE, DOOR_AT, true);
        int watch = d.watched() ? WATCH : 20;
        if (t == SETTLE + (d.watched() ? 0 : -20)) {
            measured.clear();
            measuring = true;
        }
        if (t < SETTLE + (d.watched() ? WATCH : 0)) return;
        measuring = false;
        LOG.info("apoc-facility lamplight {}: the middle of the picture over {} ticks: {}", d.name(), watch, stats(measured));
        grab(mc, d.name());
        if (door + 1 < DOORS.size()) {
            toDoor(door + 1);
            return;
        }
        LocalLights.hold(-1);
        Views.hide();
        stage = Stage.WALK;
        t = 0;
        onServer(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                p.teleportTo(server.overworld(), WALK_FROM.x, WALK_FROM.y, WALK_FROM.z, yaw(WALK_AT.subtract(WALK_FROM)), 0);
            }
        });
    }

    private static void toDoor(int to) {
        door = to;
        t = 0;
        Door d = DOORS.get(to);
        LocalLights.hold(d.held());
        if (d.goggles()) Views.show(ResourceLocation.fromNamespaceAndPath("apoc_fx", "quad"));
        else Views.hide();
        onServer(server -> {
            server.overworld().setDayTime(18000);
            server.overworld().setBlock(BEACON, light(MilitaryBlocks.EMERGENCY_BEACON.get(), Direction.NORTH, d.beacon()), Block.UPDATE_ALL);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.getAbilities().mayfly = p.getAbilities().flying = true;
                p.onUpdateAbilities();
                Vec3 way = DOOR_AT.subtract(DOOR_EYE);
                p.teleportTo(server.overworld(), DOOR_EYE.x, DOOR_EYE.y - p.getEyeHeight(), DOOR_EYE.z, yaw(way), pitch(way));
            }
        });
    }

    /** Walks towards the beam, looking at it, for {@link #WALKED} ticks; then stands. */
    private static void walkTick(Minecraft mc) {
        if (mc.player == null) return;
        // The same way all along: only the walking moves the view.
        look(mc, WALK_FROM.add(0, mc.player.getEyeHeight(), 0), WALK_AT, false);
        if (t < 20) return; // settling on the ground
        int walked = t - 20;
        if (walked == 0) {
            walking.clear();
            standing.clear();
            mc.options.keyUp.setDown(true);
            walk = true;
        }
        for (int i = 0; i < WALK_SHOTS.length; i++) if (walked == WALK_SHOTS[i]) grab(mc, "walk_" + (i + 1));
        if (walked == WALKED) {
            mc.options.keyUp.setDown(false);
            walk = false;
        }
        if (walked == WALKED + STOOD / 2) stood = true;
        if (walked == WALKED + STOOD) {
            stood = false;
            grab(mc, "walk_stood");
            LOG.info("apoc-facility lamplight walk: pixels of the beam while walking {}; standing {}; bob now {}", stats(walking), stats(standing),
                    mc.player.bob);
            mc.options.hideGui = false;
            stage = Stage.DONE;
            t = 0;
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (stage == Stage.DOORS) look(mc, DOOR_EYE, DOOR_AT, true);
        if (!measuring && !walk && !stood) return;
        RenderTarget main = mc.getMainRenderTarget();
        read(main);
        // The middle of the picture: at 1280 by 720, 320 by 200 pixels, 300 from the top.
        int x = Math.max(0, main.width / 2 - 160), y = Math.max(0, main.height / 2 - 140);
        if (measuring) measured.add(brightness(main.width, x, y, Math.min(320, main.width - x), Math.min(200, main.height - y)));
        if (walk && mc.player != null && mc.player.bob > 0.05f) walking.add(beam(main.width * main.height));
        if (stood) standing.add(beam(main.width * main.height));
    }

    /** The whole picture, from the bottom left, RGBA. */
    private static void read(RenderTarget main) {
        int size = main.width * main.height * 4;
        if (pixels == null || pixels.capacity() < size) {
            if (pixels != null) MemoryUtil.memFree(pixels);
            pixels = MemoryUtil.memAlloc(size);
        }
        pixels.clear();
        int was = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
        GL11.glReadPixels(0, 0, main.width, main.height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, was);
    }

    private static double luma(int i) {
        return 0.2126 * (pixels.get(i * 4) & 255) + 0.7152 * (pixels.get(i * 4 + 1) & 255) + 0.0722 * (pixels.get(i * 4 + 2) & 255);
    }

    /** The mean brightness, 0–255, of a part of what was read, {@code across} pixels a row; from the bottom left. */
    private static double brightness(int across, int x, int y, int width, int height) {
        double sum = 0;
        for (int row = y; row < y + height; row++) for (int i = row * across + x; i < row * across + x + width; i++) sum += luma(i);
        return sum / (width * height);
    }

    /**
     * How many of the first {@code count} pixels read are the beam's, near enough: brighter than 30 of 255 and not green.
     * At night the rest is darker, or green (the grass the searchlight lights); the stars are a few hundred.
     */
    private static double beam(int count) {
        int lit = 0;
        for (int i = 0; i < count; i++) if (luma(i) > 30 && (pixels.get(i * 4) & 255) >= 0.9 * (pixels.get(i * 4 + 1) & 255)) lit++;
        return lit;
    }

    private static String stats(List<Double> of) {
        if (of.isEmpty()) return "none";
        double least = Double.MAX_VALUE, most = 0, sum = 0;
        for (double v : of) {
            least = Math.min(least, v);
            most = Math.max(most, v);
            sum += v;
        }
        return String.format("%d frames, least %.1f, mean %.1f, most %.1f", of.size(), least, sum / of.size(), most);
    }

    private static void grab(Minecraft mc, String name) {
        String file = "apoc-facility-lamplight-" + name + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", file, m.getString()));
    }

    private static void onServer(Consumer<MinecraftServer> action) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> action.accept(server));
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static float pitch(Vec3 way) {
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private static void look(Minecraft mc, Vec3 eye, Vec3 at, boolean still) {
        if (mc.player == null) return;
        Vec3 way = at.subtract(eye);
        if (still) mc.player.setPos(eye.x, eye.y - mc.player.getEyeHeight(), eye.z);
        mc.player.setYRot(yaw(way));
        mc.player.setXRot(pitch(way));
        mc.player.yRotO = yaw(way);
        mc.player.xRotO = pitch(way);
    }

    private static BlockState light(Block block, Direction facing, PowerState state) {
        return block.defaultBlockState().setValue(PowerStateBlock.FACING, facing).setValue(PowerState.STATE, state);
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) level.setBlock(p, state, Block.UPDATE_ALL);
    }

    private static void build(ServerLevel level) {
        level.setDayTime(18000);
        // A hut with a doorway two high in the middle of its front, a floodlight on the ground before it, and the beacon over the door.
        fill(level, 0, GROUND, 0, 6, GROUND + 4, 6, Blocks.STONE_BRICKS.defaultBlockState());
        fill(level, 1, GROUND, 1, 5, GROUND + 3, 5, Blocks.AIR.defaultBlockState());
        fill(level, 3, GROUND, 0, 3, GROUND + 1, 0, Blocks.AIR.defaultBlockState());
        fill(level, -3, GROUND - 1, -9, 9, GROUND - 1, -1, Blocks.GRAY_CONCRETE.defaultBlockState());
        level.setBlock(FLOODLIGHT, light(MilitaryBlocks.FLOODLIGHT.get(), Direction.SOUTH, PowerState.ON), Block.UPDATE_ALL);
        level.setBlock(BEACON, light(MilitaryBlocks.EMERGENCY_BEACON.get(), Direction.NORTH, PowerState.BROKEN), Block.UPDATE_ALL);

        // A watchtower and its searchlight, over open ground, as in LampScenes.
        fill(level, 97, GROUND, -2, 100, GROUND + 7, 2, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlock(SEARCHLIGHT, light(MilitaryBlocks.SEARCHLIGHT.get(), Direction.EAST, PowerState.ON), Block.UPDATE_ALL);
    }
}
