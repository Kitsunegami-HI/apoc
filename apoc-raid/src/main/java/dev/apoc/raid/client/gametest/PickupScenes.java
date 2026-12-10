package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.SummaryScreen;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.extraction.Pickups;
import dev.apoc.raid.sortie.Sorties;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs a pickup, to see that the pad shows. Runs when the client starts with
 * {@code -Dapoc.raid.scenes=pickup} ({@code ./gradlew :apoc-raid:runClient -PraidScenes=pickup}). In a superflat world, in
 * Chinese: the beacon before anyone calls; the pad's edge once someone has; standing on the pad while the pickup waits;
 * and the summary, after it has left. Pictures go to {@code screenshots/apoc-raid-pickup-<shot>.png} in the run directory;
 * then the client quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class PickupScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "pickup".equals(System.getProperty("apoc.raid.scenes"));
    /** Ticks a scene is left to settle before it is shot, and to wait for anything before giving up on the run. */
    private static final int SETTLE = 30, PATIENCE = 900;
    private static final BlockPos BEACON = new BlockPos(0, -61, 0);

    private static int step = -1;
    private static int ticks;
    private static boolean shoot;

    /** What to do, what to wait for then, and the picture to take once it has settled (null for none). */
    private record Step(Consumer<Minecraft> act, Predicate<Minecraft> ready, @Nullable String shot) {}

    private static final List<Step> STEPS = List.of(
            new Step(mc -> {}, mc -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                }
                return mc.screen instanceof TitleScreen && mc.getOverlay() == null;
            }, null),
            new Step(mc -> SummaryScenes.language(mc, "zh_cn"), mc -> mc.getOverlay() == null, null),
            new Step(SummaryScenes::createWorld, mc -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null, null),
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                mc.getSingleplayerServer().execute(() -> prepare(SummaryScenes.player(mc.getSingleplayerServer())));
            }, mc -> mc.screen == null, "uncalled"),
            new Step(mc -> mc.getSingleplayerServer().execute(() -> {
                ServerPlayer player = SummaryScenes.player(mc.getSingleplayerServer());
                Pickups.call(player, BEACON, player.serverLevel().getGameTime());
            }), mc -> true, "called"),
            new Step(mc -> mc.getSingleplayerServer().execute(() -> {
                ServerPlayer player = SummaryScenes.player(mc.getSingleplayerServer());
                player.teleportTo(player.serverLevel(), 2.5, BEACON.getY() + 1, 2.5, 135, 20);
            }), mc -> ticks >= RaidConfig.callSeconds() * 20, "boarding"),
            new Step(mc -> {}, mc -> mc.screen instanceof SummaryScreen, "left"));

    private PickupScenes() {}

    /** On the server: a sortie, the beacon, and a post to look at the pad from. */
    private static void prepare(ServerPlayer player) {
        RaidConfig.SORTIE_LAYER.set(RaidConfig.SortieLayer.ON);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        player.serverLevel().setBlockAndUpdate(BEACON, Extractions.PICKUP_BEACON.get().defaultBlockState());
        BlockPos post = BEACON.offset(0, 4, 9);
        player.serverLevel().setBlockAndUpdate(post, Blocks.SMOOTH_STONE.defaultBlockState());
        player.teleportTo(player.serverLevel(), post.getX() + 0.5, post.getY() + 1, post.getZ() + 0.5, 180, 25);
        Sorties.abandon(player);
        Sorties.start(player, player.blockPosition());
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= STEPS.size()) return;
        Minecraft mc = Minecraft.getInstance();
        if (step < 0) {
            next(mc);
            return;
        }
        ticks++;
        if (ticks > PATIENCE) {
            LOG.error("apoc-raid pickup scenes gave up at step {}", step);
            step = STEPS.size();
            mc.stop();
        } else if (ticks >= SETTLE && STEPS.get(step).ready().test(mc)) {
            if (STEPS.get(step).shot() == null) next(mc);
            else if (ticks >= 2 * SETTLE) {
                mc.getToasts().clear();
                mc.gui.getChat().clearMessages(false);
                shoot = true;
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-pickup-" + STEPS.get(step).shot() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid pickup scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        if (step < STEPS.size()) STEPS.get(step).act().accept(mc);
        else {
            LOG.info("apoc-raid pickup scenes done");
            mc.stop();
        }
    }
}
