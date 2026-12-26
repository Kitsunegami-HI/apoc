package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=prologue}, with the eight mods the prologue is made of): its first eight steps gone
 * through on foot, from {@code /apoc_instance prologue} to being sent out, by the keys and the mouse a player has: the boxes
 * searched, the medicines dragged onto the body, she helped up, told to stay and called, the one asleep struck down with the
 * axe, up the stairs and through the floor; the guard's gun, its magazine filled, those in the yard shot; and, blown up, she
 * dressed and he operated on. The log says how long each took. {@code -PinstanceFrom=18}: from the guard's room on, by
 * {@code /apoc_instance step}. {@code -PinstanceDetour}: he searches the clinic first and finds the surgery kit too soon, and
 * leaves the game and comes back while she lies there burnt.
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

    private static final int FROM = Integer.getInteger("apoc.instance.from", 0);
    private static final List<Step> ALL = List.of(
            new Step("begin", p -> {
                p.setGameMode(GameType.SURVIVAL);
                p.getInventory().clearContent();
                run(p, "apoc_instance prologue");
            }, NOTHING, () -> in() && at == 0, 60),
            new Step("kit", NOBODY, () -> walk(17.5, 46.2), PrologueScenes::arrived, 10),
            new Step("kit_open", NOBODY, () -> use(17, 5, 45), () -> MC.screen != null, 100),
            new Step("kit_taken", NOBODY, PrologueScenes::takeAll, () -> at == 1, 40),
            new Step("wounds", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("bandaged", NOBODY, () -> drag("bandage", "left_arm", true), () -> at == 2, 20),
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
            new Step("splinted", NOBODY, () -> drag("splint", "left_leg", true), () -> at == 13, 40),
            new Step("out", NOBODY, () -> walk(84, 30, 86.5, 30, 86.5, 42, 90, 46), PrologueScenes::arrived, 10),
            new Step("clinic", NOBODY, () -> walk(122, 46, 127.8, 42), () -> at == 14, 40),
            new Step("post", NOBODY, () -> walk(129.5, 36.5), PrologueScenes::arrived, 10),
            new Step("post_on", NOBODY, () -> use(132, 4, 35), () -> at == 15, 30),
            new Step("glass", NOBODY, () -> walk(128, 37, 128, 32, 128.4, 29), () -> at == 16, 15),
            new Step("glass_2", NOBODY, () -> walk(), () -> true, 50),
            new Step("medicine", NOBODY, () -> walk(128.5, 28), PrologueScenes::arrived, 5),
            new Step("medicine_open", NOBODY, () -> use(128, 5, 26), () -> MC.screen != null, 110),
            new Step("medicine_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("wounds_arm", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("dressed", NOBODY, () -> drag("hemostatic_dressing", "right_arm", true), () -> at == 17, 60),
            new Step("to_guard", NOBODY, () -> walk(128.38, 29, 128.38, 32.7, 128, 37, 127, 44, 122.5, 49, 122.7, 53), PrologueScenes::arrived, 5),
            new Step("guard", NOBODY, () -> search = true, () -> MC.screen != null, 250),
            new Step("guard_taken", NOBODY, PrologueScenes::takeAll, () -> at == 18, 70),
            new Step("rounds_picked_up", NOBODY, () -> tap("key.inventory"), () -> MC.screen != null, 20),
            new Step("filled", NOBODY, PrologueScenes::fill, () -> at == 19, 15),
            new Step("reloaded", NOBODY, () -> {
                MC.player.closeContainer();
                takeUpGun();
                walk(125.5, 54.5);
            }, PrologueScenes::reloaded, 60),
            new Step("first", NOBODY, () -> shoot = true, () -> at == 21, 12),
            new Step("others", NOBODY, NOTHING, () -> true, 90),
            new Step("all_down", NOBODY, NOTHING, () -> at == 22, 50),
            new Step("to_clinic", NOBODY, () -> {
                shoot = false;
                walk(122.7, 53, 122.5, 49, 127, 44, 128, 37);
            }, () -> at == 23, 25),
            new Step("runs_up", NOBODY, () -> {
                walk(128.38, 33.4);
                turned = true;
            }, () -> true, 40),
            new Step("blast", NOBODY, NOTHING, () -> at >= 24, 3),
            new Step("out_cold", NOBODY, () -> turned = false, () -> true, 45),
            new Step("come_to", NOBODY, NOTHING, () -> at == 25, 60),
            new Step("burn_dressing", NOBODY, () -> walk(128.38, 32.7, 128.38, 28.4, 130, 28.3, 131.5, 27.6), PrologueScenes::arrived, 5),
            new Step("burn_dressing_open", NOBODY, () -> use(131, 6, 26), () -> MC.screen != null, 90),
            new Step("burn_dressing_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("beside_her", NOBODY, () -> walk(130, 28.3, 128.38, 28.4, 128.2, 32.7), PrologueScenes::arrived, 5),
            new Step("wounds_hers", NOBODY, () -> examine = true, () -> MC.screen != null, 30),
            new Step("dragged_on_her", NOBODY, () -> drag("burn_dressing", "chest", false), () -> true, 10),
            new Step("dressed_her", NOBODY, () -> drag("burn_dressing", "chest", true), () -> at == 26, 15),
            new Step("woken_again", NOBODY, () -> MC.setScreen(null), () -> true, 60),
            new Step("your_leg", NOBODY, NOTHING, () -> true, 80),
            new Step("the_bed", NOBODY, () -> walk(128.2, 32.7, 128.38, 28.4, 130, 28.3, 133.5, 27.5, 138.4, 27.3), PrologueScenes::arrived, 10),
            new Step("surgery_kit_open", NOBODY, () -> use(138, 5, 28), () -> MC.screen != null, 90),
            new Step("surgery_kit_taken", NOBODY, PrologueScenes::takeAll, () -> at == 28, 10),
            new Step("on_the_bed", NOBODY, () -> walk(137.5, 27.3), PrologueScenes::arrived, 10),
            new Step("lying", NOBODY, () -> use(137, 5, 28), () -> MC.screen != null, 40),
            new Step("operating", NOBODY, () -> operate("right_leg"), () -> true, 50),
            new Step("operated", NOBODY, NOTHING, () -> at == 29, 50),
            new Step("end", NOBODY, () -> MC.setScreen(null), () -> true, 80),
            new Step("sent_out", NOBODY, NOTHING, () -> !in(), 60));

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>(from());
        if (!Boolean.getBoolean("apoc.instance.detour")) return steps;
        steps.addAll(named(steps, "to_guard"), List.of(
                new Step("kit_too_soon", NOBODY, () -> walk(128.38, 28.4, 130, 28.3, 133.5, 27.5, 138.4, 27.3), PrologueScenes::arrived, 10),
                new Step("kit_too_soon_open", NOBODY, () -> use(138, 5, 28), () -> MC.screen != null, 90),
                new Step("kit_too_soon_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
                new Step("to_hall", NOBODY, () -> walk(133.5, 27.5, 130, 28.3, 128.38, 28.4), PrologueScenes::arrived, 5)));
        steps.addAll(named(steps, "burn_dressing"), List.of(
                new Step("come_back", NOBODY, PrologueScenes::leaveAndComeBack, () -> in() && at >= 25, 5),
                new Step("she_lies_there_still", NOBODY, () -> examine = true, () -> at == 25 && MC.screen != null, 60)));
        // The kit is on him: from her straight to the bed.
        steps.removeIf(step -> step.name().startsWith("surgery_kit"));
        steps.set(named(steps, "the_bed"), new Step("the_bed", NOBODY, () -> walk(128.2, 32.7, 128.38, 28.4, 130, 28.3, 133.5, 27.5, 137.5, 27.3), () -> arrived() && at == 28, 40));
        return steps;
    }

    /** Asked whether to back the world up before he goes in again: no. */
    private static void comeInAllTheSame(BackupConfirmScreen asked) {
        for (GuiEventListener child : List.copyOf(asked.children())) if (child instanceof Button b && b.getMessage().equals(Component.translatable("selectWorld.backupJoinSkipButton"))) b.onPress();
    }

    private static int named(List<Step> steps, String name) {
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).name().equals(name)) return i;
        throw new IllegalStateException("no step " + name);
    }

    /** Out of the world, which shuts its server, and into it again. */
    private static void leaveAndComeBack() {
        String world = MC.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        at = -1;
        MC.level.disconnect();
        MC.disconnect();
        MC.createWorldOpenFlows().openWorld(world, () -> LOG.error("PROLOGUE: he cannot come back"));
    }

    /** All of it; or, sent there by the command, from the step {@link #FROM} on. */
    private static List<Step> from() {
        if (FROM == 0) return ALL;
        List<Step> some = new ArrayList<>(List.of(ALL.getFirst(), new Step("sent_on", p -> run(p, "apoc_instance step " + Instances.of(p.server).of(p, PROLOGUE).orElseThrow().id() + " " + FROM), NOTHING, () -> at == FROM - 1, 60)));
        some.addAll(ALL.subList(named(ALL, "to_guard"), ALL.size()));
        return some;
    }

    private static final Script SCRIPT = new Script("prologue", steps(), PrologueScenes::look);
    /** Where he still has to walk to, in the template's blocks. */
    private static final List<double[]> WAY = new ArrayList<>();
    private static boolean hold, strike, sneak, search, shoot, turned, examine;
    private static boolean dragging;
    private static int clock;

    private PrologueScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (MC.screen instanceof BackupConfirmScreen asked) comeInAllTheSame(asked);
        if (MC.player != null && MC.level != null) {
            clock++;
            step();
            if (hold) helpUp();
            if (strike) strike();
            if (search) search();
            if (turned) lookAround();
            if (examine) examine();
            shoot(shoot);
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
        MC.setScreen(null);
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
        if (MC.player.horizontalCollision && clock % 40 == 0) LOG.info("PROLOGUE: something is in his way at {}", MC.player.position().subtract(place(0, 0, 0)));
        // In the door's own block too: from within it is on the far side of that.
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

    private static KeyMapping key(String name) {
        return List.of(MC.options.keyMappings).stream().filter(m -> m.getName().equals(name)).findFirst().orElse(null);
    }

    private static void tap(String key) {
        KeyMapping mapping = key(key);
        MC.setWindowActive(true);
        if (MC.screen == null) MC.mouseHandler.grabMouse();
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
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, her.getBoundingBox().getCenter()); // where she is seen to lie
        // What he looks at, not her in any case: it has to be possible to point at her.
        if (MC.hitResult instanceof EntityHitResult hit) MC.gameMode.interact(MC.player, hit.getEntity(), InteractionHand.MAIN_HAND);
        else LOG.info("PROLOGUE: he does not point at her yet");
    }

    /** The use key on the body on the floor, once he points at it. */
    private static void search() {
        for (Entity e : MC.level.entitiesForRendering()) {
            if (!EntityType.getKey(e.getType()).equals(ResourceLocation.fromNamespaceAndPath("apoc_raid", "mob_corpse")) || e.distanceTo(MC.player) > 4) continue;
            MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, e.position().add(0, 0.15, 0));
            if (clock % 6 != 0 || !(MC.hitResult instanceof EntityHitResult hit)) return;
            MC.gameMode.interact(MC.player, hit.getEntity(), InteractionHand.MAIN_HAND);
            search = false;
            return;
        }
    }

    /** The medical screen on her, by its key, once he points at her. */
    private static void examine() {
        Entity her = nearest("apoc_companion");
        if (her == null) return;
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, her.getBoundingBox().getCenter()); // where she is seen to lie
        if (clock % 6 != 0) return;
        if (MC.crosshairPickEntity == her) {
            examine = false;
            tap("key.apoc_medical.wounds");
        } else LOG.info("PROLOGUE: he does not point at her yet, but at {}", MC.crosshairPickEntity);
    }

    /** His eyes on the one that comes running. */
    private static void lookAround() {
        Entity it = nearest("apoc_mobs");
        if (it != null && arrived()) MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, it.getEyePosition());
    }

    // ---- With what is in his inventory.

    /** The gun into his hand, by its hotbar key or by swapping it there. */
    private static void takeUpGun() {
        for (Slot slot : MC.player.inventoryMenu.slots) {
            ItemStack stack = slot.getItem();
            if (slot.container != MC.player.getInventory() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ResourceLocation.fromNamespaceAndPath("tacz", "modern_kinetic_gun"))) continue;
            if (slot.getContainerSlot() >= 9) MC.gameMode.handleInventoryMouseClick(MC.player.inventoryMenu.containerId, slot.index, MC.player.getInventory().selected, ClickType.SWAP, MC.player);
            else MC.player.getInventory().selected = slot.getContainerSlot();
            return;
        }
        LOG.error("PROLOGUE: he has no gun");
    }

    /** In the inventory that is open: the rounds picked up, and clicked onto each magazine; the rest put back. */
    private static void fill() {
        var menu = MC.player.containerMenu;
        Slot rounds = slot("tacz", "ammo");
        MC.gameMode.handleInventoryMouseClick(menu.containerId, rounds.index, 0, ClickType.PICKUP, MC.player);
        for (Slot slot : List.copyOf(menu.slots)) {
            if (BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).getPath().equals("magazine")) MC.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.PICKUP, MC.player);
        }
        MC.gameMode.handleInventoryMouseClick(menu.containerId, rounds.index, 0, ClickType.PICKUP, MC.player);
    }

    private static Slot slot(String mod, String item) {
        return MC.player.containerMenu.slots.stream().filter(slot -> BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).equals(ResourceLocation.fromNamespaceAndPath(mod, item))).findFirst().orElseThrow();
    }

    /** The reload key now and then, until there is something in the gun. */
    private static boolean reloaded() {
        if (at == 19 && arrived() && clock % 40 == 0) tap("key.tacz.reload.desc");
        return at == 20;
    }

    /** Aims at the nearest of the infected and pulls the trigger now and then, by TaCZ's keys. */
    private static void shoot(boolean on) {
        KeyMapping aim = key("key.tacz.aim.desc"), trigger = key("key.tacz.shoot.desc");
        if (aim == null) return;
        Entity it = on && MC.screen == null ? nearest("apoc_mobs") : null;
        boolean sees = it != null && MC.player.hasLineOfSight(it) && it.distanceTo(MC.player) < 14;
        aim.setDown(sees);
        trigger.setDown(sees && clock % 14 == 0);
        if (it == null) return;
        MC.setWindowActive(true);
        MC.mouseHandler.grabMouse();
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, it.getEyePosition());
    }

    // ---- On the medical screen, which is another mod's: by what it is made of.

    private static AbstractWidget widget(String type) {
        for (GuiEventListener child : MC.screen.children()) if (child instanceof AbstractWidget w && w.getClass().getSimpleName().equals(type)) return w;
        throw new IllegalStateException("no " + type + " on " + MC.screen);
    }

    /** Where that part is on the figure. */
    private static Rect rect(String part) {
        try {
            AbstractWidget figure = widget("BodyFigure");
            Class<?> parts = figure.getClass().getClassLoader().loadClass("dev.apoc.medical.body.Part");
            return (Rect) figure.getClass().getMethod("rectOf", parts).invoke(figure, parts.getMethod("byId", String.class).invoke(null, part));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The medicine dragged from the inventory onto that part, with the mouse; let go there, or still held. */
    private static void drag(String medicine, String part, boolean letGo) {
        ItemGrid pack = (ItemGrid) widget("ItemGrid");
        Rect to = rect(part);
        for (int cell = 0; cell < pack.cells(); cell++) {
            if (!BuiltInRegistries.ITEM.getKey(pack.stackAt(cell).getItem()).equals(ResourceLocation.fromNamespaceAndPath("apoc_medical", medicine))) continue;
            Rect from = pack.cellRect(cell);
            if (!dragging) MC.screen.mouseClicked(from.centreX(), from.centreY(), 0);
            MC.screen.mouseDragged(to.centreX(), to.centreY(), 0, 0, 0);
            mouse(to.centreX(), to.centreY());
            if (letGo) MC.screen.mouseReleased(to.centreX(), to.centreY(), 0);
            dragging = !letGo;
            return;
        }
        LOG.error("PROLOGUE: he has no {}", medicine);
    }

    /** The part picked, and the button for surgery. */
    private static void operate(String part) {
        Rect at = rect(part);
        MC.screen.mouseClicked(at.centreX(), at.centreY(), 0);
        MC.screen.mouseReleased(at.centreX(), at.centreY(), 0);
        for (GuiEventListener child : MC.screen.children()) if (child instanceof UiButton b && b.getMessage().equals(Component.translatable("apoc_medical.screen.operate"))) b.onPress();
    }

    /** Where the game takes the mouse to be, which the screen draws what is dragged by. */
    private static void mouse(double x, double y) {
        double scale = MC.getWindow().getGuiScale();
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, MC.mouseHandler, x * scale, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, MC.mouseHandler, y * scale, "ypos");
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
