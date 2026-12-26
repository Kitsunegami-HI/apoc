package dev.apoc.instance.client.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=street_walk}, with the seven mods the prologue is made of): the sample of the
 * prologue's street gone through on foot by the keys a player has, as {@link PrologueScenes} does it for the sketch: out of the
 * lorry, round the bend, through both shops and up their stairs, to the door of the flats and home. The ways are found by the
 * script that builds it ({@code apoc-instance/tools/street/build.py --shots}) and read from {@code street_walk.json}.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class StreetWalk {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("street_walk");
    private static final ResourceLocation STREET = ApocInstance.id("prologue_street");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Consumer<ServerPlayer> NOBODY = p -> {};
    private static final Runnable NOTHING = () -> {};

    private static volatile int at = -1;
    private static volatile BlockPos corner = BlockPos.ZERO;

    private static final List<Step> STEPS = List.of(
            new Step("begin", p -> {
                p.setGameMode(GameType.SURVIVAL);
                p.getInventory().clearContent();
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), "apoc_instance prologue street");
            }, NOTHING, () -> in() && at == 0, 60),
            new Step("kit", NOBODY, () -> walk("kit"), StreetWalk::arrived, 10),
            new Step("kit_open", NOBODY, () -> use(14, 15, 63), () -> MC.screen != null, 100),
            new Step("kit_taken", NOBODY, StreetWalk::takeAll, () -> at == 1, 20),
            new Step("bandaged", p -> uses(p, "bandage"), NOTHING, () -> at == 2, 20),
            new Step("to_her", NOBODY, () -> walk("her"), StreetWalk::arrived, 20),
            new Step("woken", NOBODY, () -> hold = true, () -> at == 3, 40),
            new Step("up", NOBODY, () -> hold = false, () -> true, 10),
            new Step("out", NOBODY, () -> walk("out"), () -> at == 4 && arrived(), 5),
            new Step("bend", NOBODY, () -> walk("bend"), StreetWalk::arrived, 5),
            new Step("grocer", NOBODY, () -> walk("grocer"), StreetWalk::arrived, 10),
            new Step("grocer_upstairs", NOBODY, () -> walk("grocer_upstairs"), StreetWalk::arrived, 10),
            new Step("street", NOBODY, () -> walk("street"), () -> at == 5 && arrived(), 20),
            new Step("told_to_stay", NOBODY, () -> order(66, 10, 43), () -> at == 6, 50),
            new Step("axe", NOBODY, () -> {
                sneak = true;
                walk("axe");
            }, () -> at == 7, 50),
            new Step("beside_it", NOBODY, () -> walk("beside"), StreetWalk::arrived, 20),
            new Step("struck", NOBODY, () -> {
                strike = true;
                walk("strike");
            }, () -> at == 8, 40),
            new Step("from_under_the_awning", NOBODY, () -> walk("open"), StreetWalk::arrived, 5),
            new Step("called", NOBODY, StreetWalk::call, () -> at == 9, 60),
            new Step("noodles", NOBODY, () -> walk("noodles"), StreetWalk::arrived, 10),
            new Step("noodles_upstairs", NOBODY, () -> walk("noodles_upstairs"), StreetWalk::arrived, 10),
            new Step("bridge", NOBODY, () -> walk("bridge"), StreetWalk::arrived, 10),
            new Step("door", NOBODY, () -> walk("door"), () -> at == 10, 40),
            new Step("sent_out", NOBODY, NOTHING, () -> !in(), 60));

    private static final Script SCRIPT = new Script("street_walk", STEPS, StreetWalk::look);
    private static final List<double[]> WAY = new ArrayList<>();
    private static JsonObject ways;
    private static boolean hold, strike, sneak;
    private static int clock;

    private StreetWalk() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (MC.player != null && MC.level != null) {
            if (clock++ == 0) listen();
            step();
            if (hold) helpUp();
            if (strike) strike();
        }
        SCRIPT.tick();
    }

    private static void look(MinecraftServer server) {
        ServerPlayer player = Script.player(server);
        Instance his = Instances.of(server).of(player, STREET).orElse(null);
        ServerLevel level = Setting.OPEN_AIR.level(server);
        int step = his == null || level == null ? -1 : Telling.at(level, his);
        if (step != at) LOG.info("STREET_WALK at step {} after {} s", step, clock / 20);
        at = step;
        if (his != null) corner = his.corner().getWorldPosition().atY(64);
    }

    /** What she says and who hears it goes into the log: a line cut off by the next step shows nowhere else. Her mod is no more than there while this runs. */
    private static void listen() {
        try {
            Class<? extends Event> spoken = Class.forName("dev.apoc.companion.speech.LineSpoken").asSubclass(Event.class);
            Method key = spoken.getMethod("key"), heard = spoken.getMethod("heard");
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, spoken, said -> {
                try {
                    LOG.info("STREET_WALK she says {} at step {} after {} s, heard by {}", key.invoke(said), at, clock / 20, ((List<?>) heard.invoke(said)).size());
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void uses(ServerPlayer player, String medicine) {
        for (ItemStack stack : player.getInventory().items) {
            if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ResourceLocation.fromNamespaceAndPath("apoc_medical", medicine))) continue;
            stack.finishUsingItem(player.level(), player);
            return;
        }
        LOG.error("STREET_WALK: he has no {}", medicine);
    }

    private static boolean in() {
        return MC.level != null && MC.level.dimension() == Setting.OPEN_AIR.dimension();
    }

    private static Vec3 place(double x, double y, double z) {
        return new Vec3(corner.getX() + x, corner.getY() + y, corner.getZ() + z);
    }

    /** Has him walk one of the ways of the file. */
    private static void walk(String name) {
        if (ways == null) {
            try (Reader in = Files.newBufferedReader(MC.gameDirectory.toPath().resolve("street_walk.json"))) {
                ways = JsonParser.parseReader(in).getAsJsonObject();
            } catch (IOException e) {
                throw new IllegalStateException("no ways to walk", e);
            }
        }
        WAY.clear();
        for (JsonElement one : ways.getAsJsonArray(name)) {
            JsonArray at = one.getAsJsonArray();
            WAY.add(new double[] {at.get(0).getAsDouble(), at.get(1).getAsDouble()});
        }
    }

    private static boolean arrived() {
        return WAY.isEmpty();
    }

    /** A tick of walking: towards the next place, over what is a step high, through doors. */
    private static void step() {
        boolean walks = !WAY.isEmpty() && MC.screen == null;
        MC.options.keyUp.setDown(walks);
        MC.options.keyShift.setDown(sneak);
        MC.options.keyJump.setDown(walks && MC.player.horizontalCollision && clock % 20 < 4);
        if (!walks) return;
        Vec3 to = place(WAY.getFirst()[0], 0, WAY.getFirst()[1]), way = new Vec3(to.x - MC.player.getX(), 0, to.z - MC.player.getZ());
        if (way.length() < 0.3) {
            WAY.removeFirst();
            return;
        }
        turn((float) Math.toDegrees(Math.atan2(-way.x, way.z)), 5);
        for (double ahead : new double[] {0, 0.6, 1.2}) {
            BlockPos door = BlockPos.containing(MC.player.position().add(way.normalize().scale(ahead)));
            BlockState state = MC.level.getBlockState(door);
            if (clock % 15 == 0 && state.hasProperty(BlockStateProperties.OPEN) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    && !state.getValue(BlockStateProperties.OPEN) && !state.getCollisionShape(MC.level, door).isEmpty()) {
                MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(door), state.getValue(BlockStateProperties.HORIZONTAL_FACING), door, false));
                return;
            }
        }
    }

    private static void turn(float yaw, float pitch) {
        MC.player.setYRot(yaw);
        MC.player.setXRot(pitch);
    }

    private static void use(int x, int y, int z) {
        Vec3 middle = place(x + 0.5, y + 0.5, z + 0.5);
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, middle);
        MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(middle, MC.player.getDirection().getOpposite(), BlockPos.containing(middle), false));
    }

    private static void takeAll() {
        for (Slot slot : List.copyOf(MC.player.containerMenu.slots)) {
            if (slot.container != MC.player.getInventory() && slot.hasItem()) MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, slot.index, 0, ClickType.QUICK_MOVE, MC.player);
        }
        MC.player.closeContainer();
    }

    private static void tapCommand() {
        KeyMapping mapping = List.of(MC.options.keyMappings).stream().filter(m -> m.getName().equals("key.apoc_companion.command")).findFirst().orElseThrow();
        MC.setWindowActive(true);
        for (int action : new int[] {1, 0}) MC.keyboardHandler.keyPress(MC.getWindow().getWindow(), mapping.getKey().getValue(), 0, action, 0);
    }

    /** She is to wait there. */
    private static void order(int x, int y, int z) {
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, place(x + 0.5, y + 1, z + 0.5));
        MC.execute(() -> MC.execute(StreetWalk::tapCommand));
    }

    /** She is to come. */
    private static void call() {
        strike = sneak = false;
        WAY.clear();
        turn(-90, -80);
        MC.execute(() -> MC.execute(StreetWalk::tapCommand));
    }

    private static Entity nearest(String mod) {
        Entity nearest = null;
        for (Entity e : MC.level.entitiesForRendering()) {
            if (e instanceof LivingEntity one && one.isAlive() && EntityType.getKey(e.getType()).getNamespace().equals(mod) && (nearest == null || e.distanceTo(MC.player) < nearest.distanceTo(MC.player))) nearest = e;
        }
        return nearest;
    }

    private static void helpUp() {
        Entity her = nearest("apoc_companion");
        if (her == null || clock % 4 != 0) return;
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, her.position().add(0, 0.4, 0));
        MC.gameMode.interact(MC.player, her, InteractionHand.MAIN_HAND);
    }

    private static void strike() {
        Entity it = nearest("apoc_mobs");
        for (int slot = 0; slot < 9; slot++) if (MC.player.getInventory().getItem(slot).is(Items.IRON_AXE)) MC.player.getInventory().selected = slot;
        if (it == null || it.distanceTo(MC.player) > 6) return;
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, it.getEyePosition());
        if (clock % 25 != 0 || it.distanceTo(MC.player) > 3.2) return;
        MC.gameMode.attack(MC.player, it);
        MC.player.swing(InteractionHand.MAIN_HAND);
    }
}
