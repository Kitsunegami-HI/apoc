package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=prologue}, with the seven mods the prologue is made of): its first five steps gone
 * through on foot, from {@code /apoc_instance prologue} to being sent out, by the keys a player has: the boxes searched, she
 * helped up, told to stay and called, the one asleep struck down with the axe, up the stairs and through the floor. Only the
 * medicines are not dragged onto the body but used from the hand. The log says how long each took.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class PrologueScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("prologue");
    private static final ResourceLocation PROLOGUE = ApocInstance.id("prologue");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Consumer<ServerPlayer> NOBODY = p -> {};
    private static final Runnable NOTHING = () -> {};

    /** As the server had it last: the step the story is at, -1 for none; and where the template's lowest corner is. */
    private static volatile int at = -1;
    private static volatile BlockPos corner = BlockPos.ZERO;

    private static final List<Step> STEPS = List.of(
            new Step("begin", p -> {
                p.setGameMode(GameType.SURVIVAL);
                p.getInventory().clearContent();
                run(p, "apoc_instance prologue");
            }, NOTHING, () -> in() && at == 0, 60),
            new Step("kit", NOBODY, () -> walk(17.5, 46.2), PrologueScenes::arrived, 10),
            new Step("kit_open", NOBODY, () -> use(17, 5, 45), () -> MC.screen != null, 100),
            new Step("kit_taken", NOBODY, PrologueScenes::takeAll, () -> at == 1, 40),
            new Step("wounds", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("bandaged", p -> uses(p, "bandage"), () -> MC.setScreen(null), () -> at == 2, 20),
            new Step("to_her", NOBODY, () -> walk(20.5, 46.8), PrologueScenes::arrived, 20),
            // The key held some way beyond her waking, as one does.
            new Step("woken", NOBODY, () -> hold = true, () -> at == 3, 40),
            new Step("wake_2", NOBODY, () -> hold = false, () -> true, 90),
            new Step("wake_3", NOBODY, NOTHING, () -> true, 90),
            new Step("wake_4", NOBODY, NOTHING, () -> true, 90),
            new Step("street", NOBODY, () -> walk(24.5, 46.5, 28, 46), () -> at == 4, 20),
            new Step("street_2", NOBODY, NOTHING, () -> true, 75),
            new Step("told_to_stay", NOBODY, () -> order(26, 3, 48), () -> at == 5, 50),
            new Step("axe", NOBODY, () -> walk(29.5, 44), () -> at == 6, 50),
            new Step("beside_it", NOBODY, () -> {
                sneak = true;
                turn(-90, 0);
                walk(35.5, 45.2);
            }, PrologueScenes::arrived, 20),
            new Step("struck", NOBODY, () -> {
                strike = true;
                walk(39.2, 44.2);
            }, () -> at == 7, 40),
            new Step("called", NOBODY, PrologueScenes::call, () -> at == 8, 60),
            new Step("road", NOBODY, () -> walk(50, 46, 72, 46), PrologueScenes::arrived, 10),
            new Step("tunnel", NOBODY, () -> walk(74, 44, 74, 42), () -> at == 9, 30),
            new Step("lobby", NOBODY, () -> walk(74, 35, 74, 32, 73, 27, 75.5, 24.5, 75.5, 22.5), PrologueScenes::arrived, 5),
            new Step("stairs", NOBODY, () -> walk(81, 21.5, 82.5, 20.5, 75, 20.5), PrologueScenes::arrived, 10),
            new Step("passage", NOBODY, () -> walk(75, 22.5, 75, 26.5), PrologueScenes::arrived, 10),
            new Step("falling", NOBODY, () -> walk(78, 26.6, 80.5, 28.5), () -> at >= 10, 8),
            new Step("fallen", NOBODY, () -> walk(), () -> at == 12, 30),
            new Step("leg_2", NOBODY, NOTHING, () -> true, 90),
            new Step("splints", NOBODY, () -> walk(81.5, 30), PrologueScenes::arrived, 10),
            new Step("splints_open", NOBODY, () -> use(82, 5, 32), () -> MC.screen != null, 90),
            new Step("splints_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("wounds_leg", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("splinted", p -> uses(p, "splint"), () -> MC.setScreen(null), () -> at == 13, 40),
            new Step("out", NOBODY, () -> walk(84, 30, 86.5, 30, 86.5, 42, 90, 46), PrologueScenes::arrived, 10),
            new Step("clinic", NOBODY, () -> walk(122, 46, 127.8, 42), () -> at == 14, 40),
            new Step("post", NOBODY, () -> walk(129.5, 36.5), PrologueScenes::arrived, 10),
            new Step("post_on", NOBODY, () -> use(132, 4, 35), () -> at == 15, 30),
            new Step("glass", NOBODY, () -> walk(128, 37, 128, 32, 128.4, 29), () -> at == 16, 15),
            new Step("glass_2", NOBODY, () -> walk(), () -> true, 50),
            new Step("medicine", NOBODY, () -> walk(128.5, 28), PrologueScenes::arrived, 5),
            new Step("medicine_open", NOBODY, () -> use(128, 5, 26), () -> MC.screen != null, 110),
            new Step("medicine_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("tourniquet", p -> uses(p, "tourniquet"), NOTHING, () -> at == 17, 60),
            new Step("wounds_arm", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("dressed", p -> uses(p, "hemostatic_dressing"), () -> MC.setScreen(null), () -> at == 18, 40),
            new Step("end", NOBODY, NOTHING, () -> true, 80),
            new Step("sent_out", NOBODY, NOTHING, () -> !in(), 60));

    private static final Script SCRIPT = new Script("prologue", STEPS, PrologueScenes::look);
    /** Where he still has to walk to, in the template's blocks. */
    private static final List<double[]> WAY = new ArrayList<>();
    private static boolean hold, strike, sneak;
    private static int clock;

    private PrologueScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (MC.player != null && MC.level != null) {
            clock++;
            step();
            if (hold) helpUp();
            if (strike) strike();
        }
        SCRIPT.tick();
    }

    private static void look(MinecraftServer server) {
        ServerPlayer player = Script.player(server);
        Instance his = Instances.of(server).of(player, PROLOGUE).orElse(null);
        ServerLevel level = Setting.OPEN_AIR.level(server);
        int step = his == null || level == null ? -1 : Telling.at(level, his);
        if (step != at) LOG.info("PROLOGUE at step {} after {} s", step, clock / 20);
        at = step;
        if (his != null) corner = his.corner().getWorldPosition().atY(64);
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }

    /** Uses up one he has, as holding it to the end of its time does. */
    private static void uses(ServerPlayer player, String medicine) {
        for (ItemStack stack : player.getInventory().items) {
            if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ResourceLocation.fromNamespaceAndPath("apoc_medical", medicine))) continue;
            stack.finishUsingItem(player.level(), player);
            return;
        }
        LOG.error("PROLOGUE: he has no {}", medicine);
    }

    // ---- As a player does it.

    private static boolean in() {
        return MC.level != null && MC.level.dimension() == Setting.OPEN_AIR.dimension();
    }

    private static Vec3 place(double x, double y, double z) {
        return new Vec3(corner.getX() + x, corner.getY() + y, corner.getZ() + z);
    }

    /** Has him walk to these places, x and z in turn, one after the other. */
    private static void walk(double... to) {
        WAY.clear();
        for (int i = 0; i < to.length; i += 2) WAY.add(new double[] {to[i], to[i + 1]});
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
        if (way.length() < 0.4) {
            WAY.removeFirst();
            return;
        }
        turn((float) Math.toDegrees(Math.atan2(-way.x, way.z)), 8);
        for (double ahead : new double[] {0.6, 1.2}) {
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

    /** The use key on the block there. */
    private static void use(int x, int y, int z) {
        Vec3 middle = place(x + 0.5, y + 0.5, z + 0.5);
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, middle);
        BlockPos pos = BlockPos.containing(middle);
        MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(middle, MC.player.getDirection().getOpposite(), pos, false));
    }

    /** Everything out of the box that is open, and it shut. */
    private static void takeAll() {
        for (Slot slot : List.copyOf(MC.player.containerMenu.slots)) {
            if (slot.container != MC.player.getInventory() && slot.hasItem()) MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, slot.index, 0, ClickType.QUICK_MOVE, MC.player);
        }
        MC.player.closeContainer();
    }

    private static void tap(String key) {
        KeyMapping mapping = List.of(MC.options.keyMappings).stream().filter(m -> m.getName().equals(key)).findFirst().orElseThrow();
        MC.setWindowActive(true);
        for (int action : new int[] {1, 0}) MC.keyboardHandler.keyPress(MC.getWindow().getWindow(), mapping.getKey().getValue(), 0, action, 0);
    }

    /** Taps the squad key with his eyes on the ground there: she is to wait. */
    private static void order(int x, int y, int z) {
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, place(x + 0.5, y + 1, z + 0.5));
        MC.execute(() -> MC.execute(() -> tap("key.apoc_companion.command")));
    }

    /** And with his eyes on the sky: she is to come. */
    private static void call() {
        strike = sneak = false;
        walk();
        turn(-90, -80);
        MC.execute(() -> MC.execute(() -> tap("key.apoc_companion.command")));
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
        for (int slot = 0; slot < 9; slot++) if (MC.player.getInventory().getItem(slot).is(net.minecraft.world.item.Items.IRON_AXE)) MC.player.getInventory().selected = slot;
        if (it == null || it.distanceTo(MC.player) > 6) return;
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, it.getEyePosition());
        if (clock % 25 != 0 || it.distanceTo(MC.player) > 3.2) return;
        MC.gameMode.attack(MC.player, it);
        MC.player.swing(InteractionHand.MAIN_HAND);
    }
}
