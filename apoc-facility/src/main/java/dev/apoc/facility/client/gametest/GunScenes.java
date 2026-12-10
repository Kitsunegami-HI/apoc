package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.weapon.GunSeat;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): photographs the heavy machine gun, unmanned, manned, turned and firing. Run with
 * {@code ./gradlew :apoc-facility:runClient -PfacilityScenes=gun}.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class GunScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = "gun".equals(System.getProperty("apoc.facility.scenes"));
    private static final BlockPos GUN = new BlockPos(0, -60, 0);

    /**
     * @param yaw    which way the player looks; north is 180
     * @param manned whether they man the gun; else they stand at {@code x, z}
     * @param fires  whether they hold the trigger; then it is taken a moment after a round
     */
    private record Shot(String name, CameraType camera, float yaw, float pitch, boolean manned, double x, double z, boolean fires, boolean hud) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("idle_side", CameraType.FIRST_PERSON, 60, 20, false, 2.6, -1.2, false, false),
            new Shot("idle_behind", CameraType.FIRST_PERSON, 160, 25, false, -0.6, 3.2, false, false),
            new Shot("manned", CameraType.FIRST_PERSON, 180, 4, true, 0, 0, false, true),
            new Shot("firing", CameraType.FIRST_PERSON, 180, 3, true, 0, 0, true, true),
            new Shot("firing_down", CameraType.FIRST_PERSON, 180, 25, true, 0, 0, true, true),
            new Shot("turned", CameraType.FIRST_PERSON, 250, -20, true, 0, 0, false, true),
            new Shot("others", CameraType.THIRD_PERSON_BACK, 215, -10, true, 0, 0, true, false),
            new Shot("others_front", CameraType.THIRD_PERSON_FRONT, 150, 10, true, 0, 0, true, false));

    private enum Stage { TITLE, LOADING, WARMING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static boolean due;

    private GunScenes() {}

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
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-gun");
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
                // The view is the scene's, recoil and all the same.
                mc.player.setYRot(shot.yaw);
                mc.player.setXRot(shot.pitch);
                mc.options.keyAttack.setDown(shot.fires && ticks > 30);
                if (ticks == 60) due = true;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!due) return;
        due = false;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-facility-gun-" + SHOTS.get(index).name + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", name, m.getString()));
        next(mc);
    }

    private static void next(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        ticks = 0;
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        mc.options.setCameraType(shot.camera);
        mc.options.hideGui = !shot.hud;
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.stopRiding();
            player.teleportTo(server.overworld(), GUN.getX() + 0.5 + shot.x, GUN.getY(), GUN.getZ() + 0.5 + shot.z, shot.yaw, shot.pitch);
            if (shot.manned) GunSeat.man(player, GUN, server.overworld().getBlockState(GUN));
            for (Entity e : server.overworld().getAllEntities()) if (e instanceof IronGolem golem) golem.setHealth(golem.getMaxHealth());
        });
    }

    /** A gun behind two layers of sandbags, golems before it, and a wall behind them. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        BlockState gun = MilitaryBlocks.HEAVY_MACHINE_GUN.get().defaultBlockState().setValue(FixedWeaponBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(GUN, gun);
        level.setBlockAndUpdate(GUN.offset(4, 0, 0), gun.setValue(FixedWeaponBlock.BROKEN, true));
        for (int x = -2; x <= 2; x++) {
            level.setBlockAndUpdate(GUN.offset(x, 0, -1), MilitaryBlocks.SANDBAG.get().defaultBlockState().setValue(SandbagBlock.LAYERS, 2));
        }
        for (int x = -12; x <= 12; x++) for (int y = 0; y < 5; y++) level.setBlockAndUpdate(GUN.offset(x, y, -24), Blocks.STONE_BRICKS.defaultBlockState());
        for (int i = 0; i < 3; i++) {
            IronGolem golem = EntityType.IRON_GOLEM.create(level);
            golem.moveTo(GUN.getX() + 0.5 + (i - 1) * 4, GUN.getY(), GUN.getZ() - 12 - i * 2, 0, 0);
            golem.setNoAi(true);
            level.addFreshEntity(golem);
        }
    }
}
