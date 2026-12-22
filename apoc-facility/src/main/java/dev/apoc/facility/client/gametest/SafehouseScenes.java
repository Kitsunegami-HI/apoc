package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.military.PowerState;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): photographs a safehouse and what runs off its generator, before it is started and
 * after: the gate, the mesh fence, the repeller and its pulse. Run with
 * {@code ./gradlew :apoc-facility:runClient -PfacilityScenes=safehouse_power}.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class SafehouseScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = "safehouse_power".equals(System.getProperty("apoc.facility.scenes"));
    private static final BlockPos ORIGIN = new BlockPos(0, -61, 0), GENERATOR = ORIGIN.offset(8, 1, 11);

    /**
     * @param x     where the camera is, from the template's corner; likewise {@code y}, {@code z}
     * @param yaw   which way it looks; south is 0
     * @param power whether the generator runs
     * @param after ticks after that that it is taken
     */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, boolean power, int after, long time) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("front_off", 8, 2.2, -5, 0, 5, false, 40, 6000),
            new Shot("front_on", 8, 2.2, -5, 0, 5, true, 40, 6000),
            new Shot("gate_close", 6.4, 0.9, -0.6, -20, 5, true, 40, 6000),
            new Shot("fence", 3.8, 0.6, -0.2, 25, 8, true, 40, 6000),
            new Shot("repeller_off", 13.2, 7.2, 5.6, -20, 12, false, 40, 6000),
            new Shot("repeller_on", 13.2, 7.2, 5.6, -20, 12, true, 40, 6000),
            new Shot("pulse", 8, 12, -8, -12, 22, true, 27, 6000),
            new Shot("night", 8, 3, -8, 0, 5, true, 40, 18000),
            new Shot("night_repeller", 13.2, 7.2, 5.6, -20, 12, true, 40, 18000));

    private enum Stage { TITLE, LOADING, WARMING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static boolean due;

    private SafehouseScenes() {}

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
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-safehouse-power");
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
                mc.player.setYRot(shot.yaw);
                mc.player.setXRot(shot.pitch);
                if (++ticks == 40) power(mc.getSingleplayerServer(), shot.power);
                if (ticks == 40 + shot.after) due = true;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!due) return;
        due = false;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-facility-safehouse-" + SHOTS.get(index).name + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", name, m.getString()));
        next(mc);
    }

    private static void next(Minecraft mc) {
        ticks = 0;
        MinecraftServer server = mc.getSingleplayerServer();
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.hideGui = true;
        power(server, false);
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(shot.time);
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, ORIGIN.getX() + shot.x, ORIGIN.getY() + shot.y, ORIGIN.getZ() + shot.z, shot.yaw, shot.pitch);
        });
    }

    private static void power(MinecraftServer server, boolean on) {
        server.execute(() -> server.overworld().setBlockAndUpdate(GENERATOR,
                server.overworld().getBlockState(GENERATOR).setValue(PowerState.STATE, on ? PowerState.ON : PowerState.OFF)));
    }

    /** The woodland safehouse, with the time stopped, and someone standing against its fence. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(6000);
        level.getStructureManager().get(ApocFacility.id("safehouse/woodland")).orElseThrow().placeInWorld(level, ORIGIN, ORIGIN,
                new StructurePlaceSettings().setKnownShape(true), level.random, Block.UPDATE_CLIENTS);
        if (!level.getBlockState(GENERATOR).is(FacilityBlocks.SAFEHOUSE_GENERATOR.get())) LOG.error("no generator at {}", GENERATOR);
        Mob husk = EntityType.HUSK.create(level);
        if (husk == null) return;
        husk.setNoAi(true);
        husk.setInvulnerable(true);
        husk.moveTo(ORIGIN.getX() + 4.5, ORIGIN.getY() + 1, ORIGIN.getZ() + 1.9, 0, 0);
        level.addFreshEntity(husk);
    }
}
