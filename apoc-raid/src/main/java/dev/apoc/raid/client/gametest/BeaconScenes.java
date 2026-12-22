package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.SummaryScreen;
import dev.apoc.raid.extraction.ExtractionBeacons;
import dev.apoc.raid.sortie.Sorties;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs an extraction beacon in the hand, in the inventory, and burning, by day,
 * by night and in a cellar, early on and near its end. Runs with {@code ./gradlew :apoc-raid:runClient -PraidScenes=beacon};
 * saves {@code screenshots/apoc-raid-beacon-<scene>.png} and quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class BeaconScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "beacon".equals(System.getProperty("apoc.raid.scenes"));
    private static final int GROUND = -60, WARM_UP = 100;

    /** @param after how many ticks after it is lit the picture is taken; not lit at all if it is negative, then after as many */
    private record Scene(String name, int after, CameraType camera, float pitch, int time, boolean cellar) {}

    private static final List<Scene> SCENES = List.of(
            new Scene("in_hand", -60, CameraType.FIRST_PERSON, 5, 5000, false),
            new Scene("in_inventory", -60, CameraType.FIRST_PERSON, 5, 5000, false),
            new Scene("held", -60, CameraType.THIRD_PERSON_FRONT, 10, 5000, false),
            new Scene("at_ones_feet", 60, CameraType.FIRST_PERSON, 75, 5000, false),
            new Scene("lit", 60, CameraType.THIRD_PERSON_BACK, 25, 5000, false),
            new Scene("nearly_done", 560, CameraType.THIRD_PERSON_BACK, 25, 5000, false),
            new Scene("at_night", 60, CameraType.THIRD_PERSON_BACK, 15, 18000, false),
            new Scene("at_night_nearly_done", 560, CameraType.THIRD_PERSON_BACK, 15, 18000, false),
            new Scene("in_a_cellar", 300, CameraType.THIRD_PERSON_BACK, 20, 5000, true));

    private static int step = -2, ticks;
    private static boolean shoot;

    private BeaconScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= SCENES.size()) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (step == -2) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
                mc.setScreen(new TitleScreen());
            } else if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                SummaryScenes.createWorld(mc);
                step = -1;
            }
        } else if (step == -1) {
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) ticks = 0;
            else if (ticks == 1) {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                    // The whole overworld is out: anywhere else a sortie is over at once.
                    RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.ON);
                    RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
                    RaidConfig.RISK_MIN_DISTANCE.set(0.0);
                });
            } else if (ticks > WARM_UP) next(mc);
        } else {
            Scene scene = SCENES.get(step);
            // The summary of the scene before's sortie.
            if (mc.screen instanceof SummaryScreen) mc.setScreen(null);
            if (ticks == 40 && scene.name().equals("in_inventory")) mc.setScreen(new InventoryScreen(mc.player));
            // Lit 40 ticks in, once the ground is there to stand on.
            if (ticks == 40 && scene.after() > 0) {
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    ServerPlayer player = SummaryScenes.player(server);
                    if (!ExtractionBeacons.light(player)) LOG.error("apoc-raid beacon scene {}: not lit", scene.name());
                });
            }
            if (ticks > 40 + Math.abs(scene.after())) {
                mc.getToasts().clear();
                shoot = true;
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-beacon-" + SCENES.get(step).name() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid beacon scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        mc.setScreen(null);
        if (step >= SCENES.size()) {
            LOG.info("apoc-raid beacon scenes done");
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(step);
        mc.options.setCameraType(scene.camera());
        BlockPos at = new BlockPos(step * 200, GROUND, 8);
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            ServerPlayer player = SummaryScenes.player(server);
            level.setDayTime(scene.time());
            level.getChunk(at);
            if (scene.cellar()) {
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -1, -6), at.offset(6, 4, 6))) {
                    boolean wall = Math.abs(p.getX() - at.getX()) == 6 || Math.abs(p.getZ() - at.getZ()) == 6 || p.getY() == GROUND - 1 || p.getY() == GROUND + 4;
                    level.setBlockAndUpdate(p, (wall ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
                }
            }
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(player.getMaxHealth());
            player.setItemInHand(InteractionHand.MAIN_HAND, scene.after() < 0 ? new ItemStack(ExtractionBeacons.ITEM.get()) : ItemStack.EMPTY);
            player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 30, scene.pitch());
            if (scene.after() > 0) {
                Sorties.abandon(player);
                Sorties.start(player, at);
            }
        });
    }
}
