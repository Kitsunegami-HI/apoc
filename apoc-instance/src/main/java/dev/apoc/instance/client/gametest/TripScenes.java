package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.DeployPoints;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.DoorScreen;
import dev.apoc.instance.world.Setting;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=trip}, with apoc-ark, apoc-raid, apoc-facility, apoc-gear, apoc-mobs, apoc-medical
 * and apoc-companion): the whole way as a player goes it, with a companion. From the ark's ferry desk to the container port by
 * the ferry; a deploy point switched on; a death; back by the deploy point, to the corpse; out where one extracts; and closing
 * it at the desk. Each step waits for what should come of it, says so in the log, and is photographed. The ark has to have
 * {@code respawnAboard} on, as in the pack ({@code run/with/config/apoc_ark-server.toml}).
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class TripScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("trip");
    private static final ResourceLocation PORT = ApocInstance.id("gametest/port"), ARK = ResourceLocation.fromNamespaceAndPath("apoc_ark", "ark");
    private static final int GIVE_UP = 900;
    private static final Minecraft MC = Minecraft.getInstance();

    /**
     * @param act    what is done, on the server
     * @param client and on the client, right after
     * @param until  when it has come about, as the client sees it
     * @param settle ticks to wait then, before the picture
     */
    private record Step(String name, Consumer<ServerPlayer> act, Runnable client, BooleanSupplier until, int settle) {}

    private static final Runnable NOTHING = () -> {};
    private static final List<Step> STEPS = List.of(
            new Step("aboard", TripScenes::aboard, NOTHING, () -> in(ARK), 80),
            new Step("desk", p -> {
                hire(p);
                atTheDesk(p);
            }, NOTHING, () -> true, 40),
            new Step("ferry_screen", TripScenes::useDesk, NOTHING, () -> screen("FerryScreen"), 15),
            new Step("ferry_screen_port", p -> {}, () -> row(2), () -> true, 5),
            new Step("door", p -> {}, () -> press("apoc_ark.ferry_screen.choose"), () -> MC.screen instanceof DoorScreen, 15),
            new Step("flight_1", TripScenes::onTheBerth, () -> press("apoc_instance.door.go"), () -> MC.player.isPassenger(), 40),
            new Step("flight_2", p -> {}, NOTHING, () -> true, 60),
            new Step("gate", p -> {}, NOTHING, () -> in(Setting.OPEN_AIR.dimension().location()), 80),
            new Step("post_off", p -> facing(p, post(p)), NOTHING, () -> true, 30),
            new Step("post_on", p -> {}, TripScenes::click, () -> MC.hitResult instanceof BlockHitResult hit && MC.level.getBlockState(hit.getBlockPos()).getOptionalValue(DeployPoints.LIT).orElse(false), 20),
            new Step("dead", Entity::kill, NOTHING, () -> MC.screen instanceof DeathScreen, 25),
            new Step("respawned", p -> {}, () -> MC.player.respawn(), () -> in(ARK), 40),
            new Step("desk_again", p -> {
                MC.execute(() -> MC.setScreen(null));
                atTheDesk(p);
            }, NOTHING, () -> true, 20),
            new Step("ferry_screen_again", TripScenes::useDesk, NOTHING, () -> screen("FerryScreen"), 10),
            new Step("door_again", p -> {}, () -> {
                row(2);
                press("apoc_ark.ferry_screen.choose");
            }, () -> MC.screen instanceof DoorScreen, 10),
            new Step("door_yard", p -> {}, () -> row(1), () -> true, 5),
            new Step("yard_again", TripScenes::onTheBerth, () -> press("apoc_instance.door.go"), () -> in(Setting.OPEN_AIR.dimension().location()), 80),
            new Step("corpse", TripScenes::lookAtTheCorpse, NOTHING, () -> true, 30),
            new Step("extracting", p -> {
                BlockPos pad = marker(p, "pad");
                p.teleportTo(p.serverLevel(), pad.getX() + 0.5, pad.getY(), pad.getZ() + 0.5, Set.of(), 0, 35);
            }, NOTHING, () -> true, 80),
            new Step("extracted", p -> {}, NOTHING, () -> in(ARK), 60),
            new Step("desk_last", p -> {
                MC.execute(() -> MC.setScreen(null));
                atTheDesk(p);
            }, NOTHING, () -> true, 20),
            new Step("ferry_screen_last", TripScenes::useDesk, NOTHING, () -> screen("FerryScreen"), 10),
            new Step("door_last", p -> {}, () -> {
                row(2);
                press("apoc_ark.ferry_screen.choose");
            }, () -> MC.screen instanceof DoorScreen, 10),
            new Step("closed", p -> {}, () -> press("apoc_instance.door.close"), () -> TripScenes.open == 0, 20));

    private enum Stage { TITLE, LOADING, STEPS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, waited, index;
    private static boolean begun, happened;
    /** How many instances there are, as the server had it last. */
    private static volatile int open;

    private TripScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        MinecraftServer server = MC.getSingleplayerServer();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    InstanceScenes.createWorld(MC);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || server == null || ++ticks < 100) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                stage = Stage.STEPS;
            }
            case STEPS -> step(server, STEPS.get(index));
            default -> {}
        }
    }

    private static void step(MinecraftServer server, Step step) {
        if (MC.player == null || MC.level == null) return;
        server.execute(() -> open = Instances.of(server).all().size());
        if (!begun) {
            begun = true;
            happened = false;
            ticks = waited = 0;
            server.execute(() -> {
                step.act.accept(player(server));
                MC.execute(step.client);
            });
            return;
        }
        // Some ticks for it to get to the server and back before looking whether it has come about.
        if (!happened && ++waited > 4 && (step.until.getAsBoolean() || waited > GIVE_UP)) {
            happened = true;
            LOG.info("TRIP {} {} after {} ticks", step.name, waited > GIVE_UP ? "DID NOT HAPPEN" : "happened", waited);
        }
        if (!happened || ++ticks < step.settle) return;
        Screenshot.grab(MC.gameDirectory, String.format("trip-%02d-%s.png", index, step.name), MC.getMainRenderTarget(), said -> {});
        server.execute(() -> {
            ServerPlayer p = player(server);
            LOG.info("TRIP {}: he is in {} at {}, with {}; instances {}", step.name, p.level().dimension().location(), p.blockPosition().toShortString(),
                    p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(12), e -> e != p && of(e, "apoc_companion")).stream().map(e -> e.getName().getString()).toList(),
                    Instances.of(server).all().stream().map(i -> i + " " + i.phase().getSerializedName() + " " + i.active()).toList());
        });
        begun = false;
        // What has not come about would only have the rest wait for it in vain.
        boolean lost = waited > GIVE_UP;
        if (++index < STEPS.size() && !lost) return;
        stage = Stage.DONE;
        LOG.info("TRIP {}", lost ? "BROKEN OFF" : "done");
        server.execute(() -> MC.execute(MC::stop));
    }

    // ---- On the server.

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }

    private static boolean of(Entity entity, String mod) {
        return EntityType.getKey(entity.getType()).getNamespace().equals(mod);
    }

    private static void aboard(ServerPlayer player) {
        run(player, "apoc_ark enter");
        player.setGameMode(GameType.SURVIVAL);
        run(player, "give @s minecraft:iron_sword");
        run(player, "give @s minecraft:bread 12");
    }

    /** One of apoc-companion's, taken on. */
    private static void hire(ServerPlayer player) {
        run(player, "apoc_companion shopkeeper");
        List<LivingEntity> about = player.serverLevel().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(4), e -> of(e, "apoc_companion"));
        for (LivingEntity post : about) {
            run(player, "apoc_companion recruit " + post.getStringUUID() + " " + player.getScoreboardName());
            post.discard();
        }
    }

    /** Where the ferry stands at its berth. */
    private static BlockPos berth(ServerPlayer player) {
        for (Entity e : player.serverLevel().getAllEntities()) if (EntityType.getKey(e.getType()).toString().equals("apoc_ark:ferry")) return e.blockPosition();
        throw new IllegalStateException("no ferry at its berth");
    }

    private static BlockPos desk(ServerPlayer player) {
        BlockPos berth = berth(player);
        for (BlockPos pos : BlockPos.betweenClosed(berth.offset(-8, -2, -8), berth.offset(8, 3, 8))) {
            if (BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(pos).getBlock()).toString().equals("apoc_ark:ferry_desk")) return pos.immutable();
        }
        throw new IllegalStateException("no ferry desk by the berth at " + berth);
    }

    private static void atTheDesk(ServerPlayer player) {
        facing(player, desk(player));
    }

    /** Beside the block at {@code pos}, looking at it. */
    private static void facing(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        for (Direction way : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(way, 2);
            if (!level.getBlockState(beside).getCollisionShape(level, beside).isEmpty() || !level.getBlockState(beside.above()).getCollisionShape(level, beside.above()).isEmpty()
                    || !level.getBlockState(pos.relative(way)).getCollisionShape(level, pos.relative(way)).isEmpty()
                    || level.getBlockState(beside.below()).getCollisionShape(level, beside.below()).isEmpty()) continue;
            player.teleportTo(level, beside.getX() + 0.5, beside.getY(), beside.getZ() + 0.5, Set.of(), 0, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
            return;
        }
        throw new IllegalStateException("no room beside " + pos);
    }

    private static void useDesk(ServerPlayer player) {
        BlockPos desk = desk(player);
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(desk), Direction.UP, desk, false));
    }

    private static void onTheBerth(ServerPlayer player) {
        BlockPos berth = berth(player);
        // The choice comes from the desk first.
        player.server.tell(new net.minecraft.server.TickTask(player.server.getTickCount() + 10, () ->
                player.teleportTo(player.serverLevel(), berth.getX() + 0.5, berth.getY(), berth.getZ() + 2.5, Set.of(), 180, 0)));
    }

    private static Instance port(ServerPlayer player) {
        return Instances.of(player.server).of(player, PORT).orElseThrow(() -> new IllegalStateException("he has no port"));
    }

    private static BlockPos marker(ServerPlayer player, String name) {
        Instance port = port(player);
        return port.blueprint().orElseThrow().place(port.blueprint().orElseThrow().marker(name).orElseThrow(), port.corner());
    }

    private static BlockPos post(ServerPlayer player) {
        return marker(player, "yard");
    }

    private static void lookAtTheCorpse(ServerPlayer player) {
        for (Entity e : player.serverLevel().getAllEntities()) if (EntityType.getKey(e.getType()).toString().equals("apoc_raid:corpse")) {
            LOG.info("TRIP: his corpse lies at {}", e.blockPosition().toShortString());
            player.lookAt(EntityAnchorArgument.Anchor.EYES, e.position());
            return;
        }
        LOG.warn("TRIP: there is no corpse");
    }

    // ---- On the client.

    private static boolean in(ResourceLocation dimension) {
        return MC.level != null && MC.level.dimension().location().equals(dimension);
    }

    private static boolean screen(String name) {
        return MC.screen != null && MC.screen.getClass().getSimpleName().equals(name);
    }

    /** Picks a row of the screen's list. */
    private static void row(int number) {
        ScrollList<?> list = MC.screen.children().stream().filter(ScrollList.class::isInstance).map(c -> (ScrollList<?>) c).findFirst().orElseThrow();
        MC.screen.mouseClicked(list.getX() + 4, list.getY() + UiSkin.get().rowHeight() * (number + 0.5), 0);
    }

    private static void press(String label) {
        String text = Component.translatable(label).getString();
        MC.screen.children().stream().filter(c -> c instanceof UiButton b && b.active && b.getMessage().getString().equals(text)).findFirst()
                .ifPresentOrElse(c -> ((UiButton) c).onPress(), () -> LOG.error("TRIP: there is no button {} to press", text));
    }

    /** The use key, on what he looks at. */
    private static void click() {
        if (MC.hitResult instanceof BlockHitResult hit) MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, hit);
        else LOG.error("TRIP: he looks at nothing");
    }
}
