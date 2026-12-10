package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.gametest.TestPlayers;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.PickupQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the ferry's take-off as a passenger sees it, a picture every tick
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=takeoff}, in a squad; {@code -ParkScenes=takeoff_alone}). The squad
 * is made of players with no clients. Pictures go to {@code screenshots/takeoff_<squad>_<n>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class TakeOffScenes {
    static final String SQUAD = "takeoff", ALONE = "takeoff_alone";
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MODE = System.getProperty("apoc.ark.scenes", "");
    private static final boolean ENABLED = MODE.equals(SQUAD) || MODE.equals(ALONE);
    /** Ticks: to settle aboard, and to film after landing. */
    private static final int SETTLE = 160, AFTER = 70;
    private static final Minecraft MC = Minecraft.getInstance();

    /** What each of the squad wears and holds. */
    private static final List<List<Item>> KIT = List.of(
            List.of(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.IRON_BOOTS, Items.CROSSBOW),
            List.of(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, Items.IRON_AXE),
            List.of(Items.AIR, Items.CHAINMAIL_CHESTPLATE, Items.AIR, Items.IRON_BOOTS, Items.BOW),
            List.of(Items.GOLDEN_HELMET, Items.AIR, Items.LEATHER_LEGGINGS, Items.AIR, Items.SPYGLASS),
            List.of(Items.AIR, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.LEATHER_BOOTS, Items.SHIELD));

    private enum Stage { TITLE, LOADING, SETTLING, FILMING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frame, landed;

    private TakeOffScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-takeoff", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(TakeOffScenes::prepare);
                stage = Stage.SETTLING;
            }
            case SETTLING -> {
                if (++ticks < SETTLE) return;
                ticks = 0;
                stage = Stage.FILMING;
                onServer(p -> LOG.info("apoc-ark take-off: {}", FerryBerth.depart(p, PodLaunches.CAMP, BlockPos.ZERO)));
            }
            case FILMING -> {
                // From the last second of the countdown.
                if (++ticks < FerryBerth.COUNTDOWN - 20) return;
                Screenshot.grab(MC.gameDirectory, String.format("%s_%03d.png", MODE, frame++), MC.getMainRenderTarget(), m -> {});
                if (MC.level != null && MC.level.dimension() == Level.OVERWORLD && ++landed > AFTER) {
                    stage = Stage.DONE;
                    LOG.info("apoc-ark take-off: {} pictures", frame);
                    MC.stop();
                }
            }
            default -> {}
        }
    }

    /** Gives {@code player}, the {@code i}th of the squad, what they wear and hold. */
    static void dress(ServerPlayer player, int i) {
        List<Item> kit = KIT.get(i % KIT.size());
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
        for (int k = 0; k < slots.length; k++) player.setItemSlot(slots[k], new ItemStack(kit.get(k)));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Everyone on the berth, and a pad to land on. */
    private static void prepare(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel surface = server.overworld();
        surface.setDayTime(2000);
        LandingArea area = LandingArea.current(server).orElseThrow();
        BlockPos beacon = new BlockPos(area.centerX(), -61, area.centerZ());
        for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-3, 0, -3), beacon.offset(3, 0, 3))) surface.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        FerryBerth.setTestPads(in -> in == surface ? List.of(new PickupQuery.Pad(beacon, 3)) : List.of());
        List<ServerPlayer> squad = new ArrayList<>(List.of(player));
        for (int i = 0; i < KIT.size() && MODE.equals(SQUAD); i++) squad.add(TestPlayers.join(surface, p -> {}));
        for (int i = 0; i < squad.size(); i++) {
            ServerPlayer one = squad.get(i);
            dress(one, i);
            one.setGameMode(GameType.SURVIVAL);
            ArkTravel.bringAboard(one, FerryBerth.berth(server).orElseThrow(), ApocArk.id("scenes"));
            BlockPos berth = FerryBerth.berth(server).orElseThrow().pos();
            // The player, outside, looks at the ferry; the squad stands about.
            one.teleportTo(one.serverLevel(), berth.getX() + 0.5 + (i == 0 ? 3 : i % 2 == 0 ? 3 : -2), berth.getY(), berth.getZ() + 3.2 - (i == 0 ? 0 : i), Set.of(), i == 0 ? 110 : 45 * i, 0);
        }
    }
}
