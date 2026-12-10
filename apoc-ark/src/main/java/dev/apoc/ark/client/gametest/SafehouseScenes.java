package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.client.PodScreen;
import dev.apoc.ark.client.StorageScreen;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.warehouse.DeliveryMenu;
import dev.apoc.ark.warehouse.Warehouse;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * A walk through a safehouse with the other apoc mods ({@code ./gradlew :apoc-ark:runClient -ParkScenes=safehouse}, with
 * the jars of apoc-facility, apoc-trade and apoc-raid in {@code apoc-ark/run/mods}): start its generator, go aboard,
 * land at it from the pod screen, open the warehouse there, send things from a delivery machine for money, stand by the
 * generator until apoc-raid extracts (with {@code [sortie] enabled = true, riskMinDistance = 0} in
 * {@code run/config/apoc_raid-server.toml}), and see it fall. Pictures, and what happened in the log.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class SafehouseScenes {
    static final String MODE = "safehouse";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final int WARM_UP_TICKS = 100, GIVE_UP_TICKS = 1200;

    /**
     * A step of the walk.
     *
     * @param act    what the server does to the player
     * @param until  on the client: when it has happened
     * @param settle ticks to wait then, before the picture
     * @param note   on the server, for the log
     */
    private record Step(String name, Consumer<ServerPlayer> act, BooleanSupplier until, int settle, @Nullable Consumer<ServerPlayer> note) {}

    private static final Minecraft MC = Minecraft.getInstance();
    private static volatile BlockPos generator;
    private static final List<Step> STEPS = List.of(
            new Step("started", SafehouseScenes::start, () -> true, 60,
                    p -> LOG.info("safehouses on: {}", Safehouses.query().active(p.server.overworld()))),
            new Step("aboard", p -> ArkTravel.bringAboard(p, ArkState.get(p.server).spot(ArkPoint.POD_BAY).orElseThrow(), ApocArk.id("scenes")),
                    () -> in(ArkDimension.key()), 60, null),
            new Step("pod_screen", p -> PodScreens.open(p, pod(p)), () -> MC.screen instanceof PodScreen, 100,
                    p -> LOG.info("offered: {}", Safehouses.underTheArk(p.server))),
            new Step("landed", p -> MC.execute(SafehouseScenes::deploy), () -> in(Level.OVERWORLD), 50,
                    p -> LOG.info("landed at {}, the generator at {}", p.blockPosition(), generator)),
            new Step("cabinet", p -> {
                Warehouse.of(p).setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
                use(p, generator.north(3));
            }, () -> MC.screen instanceof StorageScreen<?>, 20, null),
            new Step("machine", p -> {
                p.closeContainer();
                Wallet.get().deposit(p.getUUID(), 100, ApocArk.id("scenes"));
                use(p, generator.north(3).east());
                p.containerMenu.getSlot(0).set(new ItemStack(Items.IRON_INGOT, 40));
                p.containerMenu.getSlot(1).set(new ItemStack(Items.GUNPOWDER, 12));
            }, () -> MC.screen instanceof StorageScreen<?>, 20, p -> LOG.info("wallet present {}, balance {}", Wallet.present(), Wallet.get().balance(p.getUUID()))),
            new Step("sent", p -> p.containerMenu.clickMenuButton(p, DeliveryMenu.SEND), () -> true, 20,
                    p -> LOG.info("outcome {}, balance {}, warehouse {}", ((DeliveryMenu) p.containerMenu).outcome(), Wallet.get().balance(p.getUUID()),
                            List.of(Warehouse.of(p).getStackInSlot(0), Warehouse.of(p).getStackInSlot(1), Warehouse.of(p).getStackInSlot(2)))),
            new Step("waiting", ServerPlayer::closeContainer, () -> true, 40, null),
            new Step("extracted", p -> p.teleportTo(p.serverLevel(), generator.getX() - 1.5, generator.getY(), generator.getZ() + 0.5, Set.of(), -90, 20),
                    () -> in(ArkDimension.key()), 60, null),
            new Step("again", p -> {
                MC.execute(() -> MC.setScreen(null));
                PodLaunches.launchToSafehouse(p, generator);
            }, () -> in(Level.OVERWORLD), 40, null),
            new Step("cabinet_again", p -> use(p, generator.north(3)), () -> MC.screen instanceof StorageScreen<?>, 20, null),
            new Step("fallen", p -> LOG.info("hit: {}", SafehouseQuery.get().hit(p.serverLevel(), generator, 1_000_000, null)), () -> MC.screen == null, 20,
                    p -> LOG.info("safehouses on: {}, the menu is {}", Safehouses.query().active(p.server.overworld()), p.containerMenu.getClass().getSimpleName())));

    private enum Stage { TITLE, LOADING, WARMING, STEPS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, waited, index;
    private static boolean begun, happened;

    private SafehouseScenes() {}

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
                    MC.getWindow().setWindowed(1280, 960);
                    MC.options.guiScale().set(3);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-safehouse", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                stage = Stage.WARMING;
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) stage = Stage.STEPS;
            }
            case STEPS -> step(STEPS.get(index));
            default -> {}
        }
    }

    private static void step(Step step) {
        MinecraftServer server = MC.getSingleplayerServer();
        if (!begun) {
            begun = true;
            happened = false;
            ticks = waited = 0;
            LOG.info("apoc-ark walk: {}", step.name());
            server.execute(() -> step.act().accept(server.getPlayerList().getPlayers().getFirst()));
            return;
        }
        // Two ticks for the server to act before looking whether it has happened.
        if (!happened && ++waited > 2 && (step.until().getAsBoolean() || waited > GIVE_UP_TICKS)) {
            happened = true;
            LOG.info("apoc-ark walk: {} {} after {} ticks", step.name(), waited > GIVE_UP_TICKS ? "DID NOT HAPPEN" : "happened", waited);
        }
        if (!happened || ++ticks < step.settle()) return;
        String name = "apoc-ark-safehouse_" + step.name() + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> {});
        if (step.note() != null) server.execute(() -> step.note().accept(server.getPlayerList().getPlayers().getFirst()));
        begun = false;
        if (++index >= STEPS.size()) {
            stage = Stage.DONE;
            server.execute(() -> MC.execute(() -> {
                LOG.info("apoc-ark walk done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                MC.stop();
            }));
        }
    }

    private static boolean in(ResourceKey<Level> dimension) {
        return MC.level != null && MC.level.dimension().equals(dimension);
    }

    /** On the surface: a generator, a cabinet and a machine by it; the player starts the generator. */
    private static void start(ServerPlayer player) {
        ServerLevel level = player.server.overworld();
        BlockPos at = level.getSharedSpawnPos();
        generator = new BlockPos(at.getX() + 60, -60, at.getZ() + 40);
        level.getChunk(generator);
        level.setBlockAndUpdate(generator, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("apoc_facility:safehouse_generator")).defaultBlockState());
        level.setBlockAndUpdate(generator.north(3), ArkBlocks.WAREHOUSE_CABINET.get().defaultBlockState().setValue(
                HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(generator.north(3).east(), ArkBlocks.DELIVERY_MACHINE.get().defaultBlockState().setValue(
                HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, generator.getX() - 2.5, generator.getY(), generator.getZ() + 2.5, Set.of(), -135, 20);
        use(player, generator);
    }

    /** One of the pods in the bay. */
    private static BlockPos pod(ServerPlayer player) {
        for (BlockPos p : BlockPos.betweenClosed(player.blockPosition().offset(-5, -1, -5), player.blockPosition().offset(5, 2, 5))) {
            if (player.level().getBlockState(p).is(ArkBlocks.LANDING_POD.get())) return p.immutable();
        }
        throw new IllegalStateException("no pod in the bay");
    }

    /** Presses the safehouse's button on the pod screen. */
    private static void deploy() {
        Component label = Component.translatable("apoc_ark.pod_screen.safehouse", 1);
        MC.screen.children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(label.getString()))
                .findFirst().ifPresentOrElse(c -> ((Button) c).onPress(), () -> LOG.error("apoc-ark walk: no button for the safehouse"));
    }

    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
    }
}
