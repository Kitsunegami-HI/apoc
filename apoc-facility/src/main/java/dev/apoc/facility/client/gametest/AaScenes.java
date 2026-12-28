package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.client.weapon.BallTurretClient;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.weapon.BallTurretBlock;
import dev.apoc.facility.weapon.BallTurretSeat;
import dev.apoc.facility.weapon.BallTurretWeapon;
import dev.apoc.facility.weapon.WeaponPayloads;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): photographs the AA turret's rounds, their tracers and the white trails they
 * leave, as they fly and as the trails bend and thin away after. Run with
 * {@code ./gradlew :apoc-facility:runClient -PfacilityScenes=aa}. The rounds are the client's own, handed to it as the
 * server's shots are ({@link BallTurretClient#shot}), so that the camera can stand anywhere: a burst north, climbing
 * a little, out of reach. Use {@code -PfacilityScenes=aa_style} for both installations, their access routes,
 * and the gunner's view at the two pitch limits.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class AaScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean STYLE = "aa_style".equals(System.getProperty("apoc.facility.scenes"));
    private static final boolean ON = STYLE || "aa".equals(System.getProperty("apoc.facility.scenes"));
    private static final BlockPos CORE = new BlockPos(0, STYLE ? 65 : -59, 0);
    /** Rounds a burst, ticks between them, how far they fly, how far they stray. */
    private static final int ROUNDS = 16, EVERY = 2;
    private static final double REACH = 150;
    private static final float STRAY = 0.4F;
    /** Ticks to wait before a burst, for the last one's trails to be gone and the view to settle. */
    private static final int CLEAR = 150;

    /**
     * @param x     where the camera is, from the turret's core; likewise {@code y}, {@code z}
     * @param yaw   which way it looks; north is 180
     * @param climb how steeply the rounds go up, in degrees
     * @param after ticks after the burst's last round that it is taken
     * @param time  the time of day
     */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, float climb, int after, long time) {}

    private static final List<Shot> SHOTS = STYLE ? List.of(
            new Shot("deck", 2.9, 0.12, -2.6, 37, 18, 0, 0, 6000),
            new Shot("belly", 3.15, 5.45, -2.4, 41, -19, 0, 0, 6000),
            new Shot("rear", -1, -0.5, 4.5, 200, 9, 0, 0, 6000),
            new Shot("hatch", .5, 10.05, .9, 180, 83, 0, 0, 6000),
            new Shot("pair", 7.2, 2.85, -8.4, 37, 0, 0, 0, 6000),
            new Shot("dusk", 3.1, -.15, -2.5, 40, 14, 0, 0, 13000),
            new Shot("flank", 4.4, -.55, -.6, 72, 8, 0, 0, 6000),
            new Shot("items", -.5, 0, -4, 0, 10, 0, 0, 6000),
            new Shot("sight", .5, 0, .5, 215, 0, 0, 0, 6000),
            new Shot("zenith", .5, 0, .5, 215, -85, 0, 0, 6000),
            new Shot("nadir", .5, 8, .5, 215, 85, 0, 0, 6000)) : List.of(
            new Shot("behind_burst", 0.5, 2.6, 7, 180, -2, 8, 0, 6000),
            new Shot("behind_2s", 0.5, 2.6, 7, 180, -2, 8, 40, 6000),
            new Shot("side_burst", 30, -0.4, -40, 100, -24, 14, 0, 6000),
            new Shot("side_1s", 30, -0.4, -40, 100, -24, 14, 20, 6000),
            new Shot("side_2s", 30, -0.4, -40, 100, -24, 14, 40, 6000),
            new Shot("side_4s", 30, -0.4, -40, 100, -24, 14, 80, 6000),
            new Shot("side_6s", 30, -0.4, -40, 100, -24, 14, 120, 6000),
            new Shot("close_burst", 3.5, -0.4, -45, 0, -8, 3, 0, 6000),
            new Shot("close_2s", 3.5, -0.4, -45, 0, -8, 3, 40, 6000),
            new Shot("dusk_side_1s", 30, -0.4, -40, 100, -24, 14, 20, 12600),
            new Shot("night_side_1s", 30, -0.4, -40, 100, -24, 14, 20, 18000));

    private enum Stage { TITLE, LOADING, WARMING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static boolean due;
    private static final RandomSource RANDOM = RandomSource.create(20261215L);

    private AaScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-aa");
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.getSingleplayerServer().execute(() -> build(mc.getSingleplayerServer()));
                stage = Stage.WARMING;
                ticks = 0;
            }
            case WARMING -> {
                // Sodium may miss what changes as a world loads (any block): have it all drawn again.
                if (++ticks == 60) mc.levelRenderer.allChanged();
                if (ticks >= 100) {
                    stage = Stage.SHOOTING;
                    next(mc);
                }
            }
            case SHOOTING -> {
                Shot shot = SHOTS.get(index);
                ticks++;
                mc.player.setYRot(shot.yaw);
                mc.player.setXRot(shot.pitch);
                int round = (ticks - CLEAR) / EVERY;
                if (!STYLE && ticks >= CLEAR && (ticks - CLEAR) % EVERY == 0 && round < ROUNDS) fire(round % 2 == 0, shot.climb);
                if (ticks == (STYLE ? 44 : CLEAR + (ROUNDS - 1) * EVERY + shot.after)) due = true;
            }
            default -> {}
        }
    }

    /** One round, as the server would send it: from the left barrel or the right, north and {@code climb} degrees up. */
    private static void fire(boolean left, float climb) {
        Vec3 pivot = Vec3.atLowerCornerOf(CORE).add(BallTurretWeapon.PIVOT);
        float yaw = 180 + (RANDOM.nextFloat() - 0.5F) * 2 * STRAY, pitch = -climb + (RANDOM.nextFloat() - 0.5F) * 2 * STRAY;
        Vec3 on = Vec3.directionFromRotation(pitch, yaw);
        Vec3 right = Vec3.directionFromRotation(0, 180 + 90).normalize();
        Vec3 muzzle = pivot.add(right.scale((left ? -1 : 1) * BallTurretWeapon.BARREL_OFFSET)).add(on.scale(BallTurretWeapon.BARREL_LENGTH));
        BallTurretClient.shot(new WeaponPayloads.TurretShot(-1, muzzle, muzzle.add(on.scale(REACH)), false, false, left));
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!due) return;
        due = false;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-facility-aa-" + SHOTS.get(index).name + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", name, m.getString()));
        next(mc);
    }

    private static void next(Minecraft mc) {
        ticks = 0;
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.hideGui = !shot.name.equals("items");
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(shot.time);
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            if (player.isPassenger()) player.stopRiding();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, CORE.getX() + shot.x, CORE.getY() + shot.y, CORE.getZ() + shot.z, shot.yaw, shot.pitch);
            if (shot.name.equals("items")) {
                player.getInventory().setItem(0, new ItemStack(MilitaryBlocks.ARK_AA_TURRET.get()));
                player.getInventory().setItem(1, new ItemStack(MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get()));
            }
            if (shot.name.equals("sight") || shot.name.equals("zenith") || shot.name.equals("nadir")) {
                BlockPos core = CORE.above((int) shot.y);
                BallTurretSeat.man(player, core, level.getBlockState(core));
            }
        });
    }

    /** The turret on open ground, facing north, with the time stopped. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, server);
        level.setDayTime(6000);
        level.setBlockAndUpdate(CORE, MilitaryBlocks.ARK_AA_TURRET.get().defaultBlockState().setValue(BallTurretBlock.FACING, Direction.NORTH));
        BallTurretBlock.placeParts(level, CORE, Direction.NORTH, false);
        if (STYLE) {
            BlockPos top = CORE.above(8);
            for (int x = -4; x <= 4; x++) {
                for (int z = -3; z <= 4; z++) {
                    var tile = (Math.abs(x) == 4 || z == -3 ? Blocks.POLISHED_ANDESITE : Blocks.QUARTZ_BRICKS).defaultBlockState();
                    level.setBlockAndUpdate(CORE.offset(x, -2, z), tile);
                    if (x != 0 || z != 0) level.setBlockAndUpdate(top.offset(x, 2, z), tile);
                }
            }
            level.setBlockAndUpdate(top, MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get().defaultBlockState().setValue(BallTurretBlock.FACING, Direction.NORTH));
            BallTurretBlock.placeParts(level, top, Direction.NORTH, true);
        }
    }
}
