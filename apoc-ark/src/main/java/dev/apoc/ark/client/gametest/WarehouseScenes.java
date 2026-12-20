package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.FacingBlock;
import dev.apoc.ark.gametest.StandInGear;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.warehouse.Delivery;
import dev.apoc.ark.warehouse.DeliveryMenu;
import dev.apoc.ark.warehouse.Warehouse;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.slf4j.Logger;

/**
 * The warehouse scenes ({@code ./gradlew :apoc-ark:runClient -ParkScenes=warehouse}): in the arrivals hall, the
 * warehouse cabinet and a delivery machine, and their screens, at the smallest interface there is (320 by 240). Then
 * both again with a rig of 8 and a backpack of 27 on (apoc-gear stood in for, {@link StandInGear}), at 427 by 320, and
 * the warehouse at 320 by 240, where its column goes past the window's sides.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class WarehouseScenes {
    static final String MODE = "warehouse";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    /** Ticks to let the world, then each scene, settle before its picture. */
    private static final int WARM_UP_TICKS = 160, SETTLE_TICKS = 30;

    /** A picture, what the server does for it, and the GUI scale (0: as it is). */
    private record Scene(String name, int scale, Consumer<ServerPlayer> set) {
        Scene(String name, Consumer<ServerPlayer> set) {
            this(name, 0, set);
        }
    }

    private static final List<Scene> SCENES = List.of(
            new Scene("blocks", WarehouseScenes::blocks),
            new Scene("warehouse", WarehouseScenes::warehouse),
            new Scene("delivery", WarehouseScenes::delivery),
            new Scene("delivery_cannot_pay", p -> p.containerMenu.clickMenuButton(p, DeliveryMenu.SEND)),
            new Scene("warehouse_carried", 3, WarehouseScenes::warehouseCarried),
            new Scene("warehouse_carried_small", 4, p -> {}),
            new Scene("delivery_carried", 3, WarehouseScenes::deliveryCarried));

    private enum Stage { TITLE, LOADING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static volatile BlockPos cabinet;

    private WarehouseScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 960);
                    mc.options.guiScale().set(4);
                    mc.resizeDisplay();
                    PodScenes.createWorld(mc, "apoc-ark-warehouse", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> aboard(server));
                stage = Stage.SCENES;
                ticks = -WARM_UP_TICKS;
            }
            case SCENES -> {
                MinecraftServer server = mc.getSingleplayerServer();
                if (++ticks == 0) {
                    Scene scene = SCENES.get(index);
                    if (scene.scale() > 0 && mc.options.guiScale().get() != scene.scale()) {
                        mc.options.guiScale().set(scene.scale());
                        mc.resizeDisplay();
                    }
                    server.execute(() -> scene.set().accept(server.getPlayerList().getPlayers().getFirst()));
                } else if (ticks >= SETTLE_TICKS) {
                    String name = "apoc-ark-" + SCENES.get(index).name() + ".png";
                    Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-ark scene {}: {}", name, m.getString()));
                    ticks = -1;
                    if (++index >= SCENES.size()) {
                        stage = Stage.DONE;
                        LOG.info("apoc-ark warehouse scenes done: pictures in {}", mc.gameDirectory.toPath().resolve("screenshots"));
                        mc.stop();
                    }
                }
            }
            default -> {}
        }
    }

    private static void aboard(MinecraftServer server) {
        ArkState.Spot arrivals = ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow();
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"));
        ServerLevel ark = ArkDimension.level(server);
        for (BlockPos p : BlockPos.betweenClosed(arrivals.pos().offset(-4, 0, -4), arrivals.pos().offset(4, 3, 4))) {
            if (ark.getBlockState(p).is(ArkBlocks.WAREHOUSE_CABINET.get())) cabinet = p.immutable();
        }
    }

    private static void blocks(ServerPlayer player) {
        player.serverLevel().setBlockAndUpdate(cabinet.east(),
                ArkBlocks.DELIVERY_MACHINE.get().defaultBlockState().setValue(FacingBlock.FACING, Direction.NORTH));
        player.teleportTo(player.serverLevel(), cabinet.getX() + 1, cabinet.getY(), cabinet.getZ() - 2.5, Set.of(), 0, 25);
    }

    private static void warehouse(ServerPlayer player) {
        int i = 0;
        for (Item item : List.of(Items.DIAMOND, Items.IRON_INGOT, Items.COOKED_BEEF, Items.GUNPOWDER, Items.GOLDEN_APPLE)) {
            Warehouse.of(player).setStackInSlot(i * 4, new ItemStack(item, 7 * ++i));
        }
        use(player, cabinet);
    }

    private static void delivery(ServerPlayer player) {
        // Money enough for nothing: the price shows, and sending fails.
        Delivery.setTestWallet(new Wallet() {
            @Override
            public long balance(UUID who) {
                return 0;
            }

            @Override
            public boolean withdraw(UUID who, long amount, ResourceLocation reason) {
                return false;
            }

            @Override
            public boolean deposit(UUID who, long amount, ResourceLocation reason) {
                return false;
            }
        });
        player.closeContainer();
        use(player, cabinet.east());
        player.containerMenu.getSlot(0).set(new ItemStack(Items.IRON_INGOT, 40));
        player.containerMenu.getSlot(1).set(new ItemStack(Items.GUNPOWDER, 12));
    }

    /** A rig and a backpack on, with things in them, and the warehouse open. */
    private static void warehouseCarried(ServerPlayer player) {
        player.closeContainer();
        StandInGear stand = StandInGear.install();
        stand.carrying(player, 8, 27);
        ItemStackHandler rig = stand.inside(player, GearQuery.RIG), pack = stand.inside(player, GearQuery.BACKPACK);
        rig.setStackInSlot(0, new ItemStack(Items.BREAD, 6));
        rig.setStackInSlot(3, new ItemStack(Items.ARROW, 48));
        pack.setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 64));
        pack.setStackInSlot(4, new ItemStack(Items.IRON_INGOT, 21));
        pack.setStackInSlot(13, new ItemStack(Items.GUNPOWDER, 9));
        pack.setStackInSlot(26, new ItemStack(Items.DIAMOND, 2));
        use(player, cabinet);
    }

    /** The same on, and the delivery machine open with something in it. */
    private static void deliveryCarried(ServerPlayer player) {
        player.closeContainer();
        use(player, cabinet.east());
        player.containerMenu.getSlot(0).set(new ItemStack(Items.IRON_INGOT, 40));
    }

    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
    }
}
