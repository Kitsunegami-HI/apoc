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
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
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
 * Development only ({@code -PinstanceScenes=prologue}, with the mods the prologue is made of): all of it gone through on foot, from
 * {@code /apoc_instance prologue} to the arrivals hall, by the keys and the mouse a player has: the boxes searched, the medicines
 * dragged onto the body, she helped up, told to stay and called, the one asleep struck down with the axe, up the stairs and through
 * the floor; the guard's gun, its magazine filled, those in the yard shot; and, blown up, she dressed and he operated on; up the dike
 * and over the fields, the generator, the ferry, and home. The log says how long each took. The ways are found by the script that
 * builds the street and read from {@code street_walk.json} ({@code apoc-instance/tools/street/build.py --shots}).
 * {@code -PinstanceFrom=19}: from the guard's room on, by {@code /apoc_instance step}; {@code 31}: from the clinic on, unhurt.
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
            new Step("kit", NOBODY, () -> walk("kit"), PrologueScenes::arrived, 10),
            new Step("kit_open", NOBODY, () -> use("bandages"), () -> MC.screen != null, 100),
            new Step("kit_taken", NOBODY, PrologueScenes::takeAll, () -> at == 1, 40),
            new Step("wounds", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("bandaged", NOBODY, () -> drag("bandage", "left_arm", true), () -> at == 2, 20),
            new Step("to_her", NOBODY, () -> walk("her"), PrologueScenes::arrived, 20),
            // The key held some way beyond her waking, as one does.
            new Step("woken", NOBODY, () -> hold = true, () -> at == 3, 70),
            new Step("out", NOBODY, () -> {
                hold = false;
                walk("out");
            }, () -> at == 4 && arrived(), 60),
            new Step("bend", NOBODY, () -> walk("bend"), PrologueScenes::arrived, 40),
            new Step("street", NOBODY, () -> walk("grocer", "street"), () -> at == 5 && arrived(), 75),
            new Step("told_to_stay", NOBODY, () -> order(66, 10, 43), () -> at == 6, 50),
            new Step("axe", NOBODY, () -> {
                sneak = true;
                walk("axe");
            }, () -> at == 7, 50),
            new Step("beside_it", NOBODY, () -> walk("beside"), PrologueScenes::arrived, 20),
            new Step("struck", NOBODY, () -> {
                strike = true;
                walk("strike");
            }, () -> at == 8, 40),
            new Step("from_under_the_awning", NOBODY, () -> {
                strike = sneak = false;
                walk("open");
            }, PrologueScenes::arrived, 5),
            new Step("called", NOBODY, PrologueScenes::call, () -> at == 9, 60),
            new Step("bridge", NOBODY, () -> walk("noodles", "bridge"), PrologueScenes::arrived, 30),
            new Step("door", NOBODY, () -> walk("door"), () -> at == 10, 20),
            new Step("falling", NOBODY, () -> walk("flat"), () -> at >= 11, 8),
            new Step("fallen", NOBODY, () -> stand(), () -> at == 13, 30),
            new Step("leg_2", NOBODY, NOTHING, () -> true, 90),
            new Step("splints", NOBODY, () -> walk("splints"), PrologueScenes::arrived, 10),
            new Step("splints_open", NOBODY, () -> use("splints"), () -> MC.screen != null, 90),
            new Step("splints_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("wounds_leg", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("splinted", NOBODY, () -> drag("splint", "left_leg", true), () -> at == 14, 40),
            new Step("lane", NOBODY, () -> walk("lane"), PrologueScenes::arrived, 30),
            new Step("clinic", NOBODY, () -> walk("clinic"), () -> at == 15 && arrived(), 40),
            new Step("post_on", NOBODY, () -> use(155, 11, 39), () -> at == 16, 30),
            new Step("glass", NOBODY, () -> walk("hall"), () -> at == 17, 15),
            new Step("glass_2", NOBODY, () -> stand(), () -> true, 50),
            new Step("medicine", NOBODY, () -> walk("dressings"), PrologueScenes::arrived, 5),
            new Step("medicine_open", NOBODY, () -> use("dressings"), () -> MC.screen != null, 110),
            new Step("medicine_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("wounds_arm", NOBODY, () -> tap("key.apoc_medical.wounds"), () -> MC.screen != null, 30),
            new Step("dressed", NOBODY, () -> drag("hemostatic_dressing", "right_arm", true), () -> at == 18, 60),
            new Step("to_guard", NOBODY, () -> walk("out_again", "guard"), PrologueScenes::arrived, 5),
            new Step("guard", NOBODY, () -> search = true, () -> MC.screen != null, 250),
            new Step("guard_taken", NOBODY, PrologueScenes::takeAll, () -> at == 19, 70),
            new Step("rounds_picked_up", NOBODY, () -> tap("key.inventory"), () -> MC.screen != null, 20),
            new Step("filled", NOBODY, PrologueScenes::fill, () -> at == 20, 15),
            new Step("reloaded", NOBODY, () -> {
                MC.player.closeContainer();
                takeUpGun();
                walk("yard_door");
            }, PrologueScenes::reloaded, 60),
            new Step("first", NOBODY, () -> shoot = true, () -> at == 22, 12),
            new Step("others", NOBODY, NOTHING, () -> true, 90),
            new Step("all_down", NOBODY, NOTHING, () -> at == 23, 50),
            new Step("to_clinic", NOBODY, () -> {
                shoot = false;
                walk("porch");
            }, () -> at == 24, 15),
            new Step("runs_up", NOBODY, () -> turned = true, () -> true, 40),
            new Step("blast", NOBODY, NOTHING, () -> at >= 25, 3),
            new Step("out_cold", NOBODY, () -> turned = false, () -> true, 45),
            new Step("come_to", NOBODY, NOTHING, () -> at == 26, 60),
            new Step("burn_dressing", NOBODY, () -> walk("burn_dressings"), PrologueScenes::arrived, 5),
            new Step("burn_dressing_open", NOBODY, () -> use("burn_dressings"), () -> MC.screen != null, 90),
            new Step("burn_dressing_taken", NOBODY, PrologueScenes::takeAll, () -> MC.screen == null, 10),
            new Step("beside_her", NOBODY, () -> walk("her_burnt"), PrologueScenes::arrived, 5),
            new Step("wounds_hers", NOBODY, () -> examine = true, () -> MC.screen != null, 30),
            new Step("dragged_on_her", NOBODY, () -> drag("burn_dressing", "chest", false), () -> true, 10),
            new Step("dressed_her", NOBODY, () -> drag("burn_dressing", "chest", true), () -> at == 27, 15),
            new Step("woken_again", NOBODY, () -> MC.setScreen(null), () -> true, 60),
            new Step("your_leg", NOBODY, NOTHING, () -> true, 80),
            new Step("the_bed", NOBODY, () -> walk("surgery_kit"), PrologueScenes::arrived, 10),
            new Step("surgery_kit_open", NOBODY, () -> use("surgery_kit"), () -> MC.screen != null, 90),
            new Step("surgery_kit_taken", NOBODY, PrologueScenes::takeAll, () -> at == 29, 10),
            new Step("on_the_bed", NOBODY, () -> walk("bed"), PrologueScenes::arrived, 10),
            new Step("lying", NOBODY, () -> use("bed"), () -> MC.screen != null, 40),
            new Step("operating", NOBODY, () -> operate("right_leg"), () -> true, 50),
            new Step("operated", NOBODY, NOTHING, () -> at == 30, 50),
            new Step("rested", NOBODY, () -> MC.setScreen(null), () -> true, 160),
            new Step("off_the_bed", NOBODY, () -> sneak = true, () -> !MC.player.isPassenger(), 5),
            new Step("steps", NOBODY, () -> {
                sneak = false;
                walk("steps");
            }, PrologueScenes::arrived, 20),
            new Step("dike", NOBODY, () -> walk("dike"), () -> at == 31 && arrived(), 60),
            new Step("balloon", NOBODY, () -> turn(-90, -6), () -> true, 120),
            new Step("fields", NOBODY, () -> walk("gateway"), () -> at == 32, 20),
            new Step("into_it", NOBODY, () -> walk("gateway", "shelter"), () -> at == 33, 5),
            new Step("they_come", NOBODY, () -> {
                stand();
                turn(90, 2);
            }, () -> true, 25),
            new Step("generator", NOBODY, () -> walk("generator"), PrologueScenes::arrived, 5),
            new Step("started", NOBODY, () -> use("generator"), () -> at == 34, 40),
            new Step("gate_down", NOBODY, () -> turn(90, 0), () -> true, 60),
            new Step("pad", NOBODY, () -> walk("pad"), () -> at == 35 && arrived(), 30),
            // It comes down the way he faces, its ramp towards him.
            new Step("faces_it", NOBODY, () -> turn(90, 20), () -> true, 20),
            new Step("ferry_called", NOBODY, () -> use("beacon"), () -> at == 36, 100),
            new Step("ferry_comes", NOBODY, () -> turn(90, -25), () -> true, 170),
            new Step("ferry_down", NOBODY, () -> turn(90, -3), () -> true, 70),
            new Step("aboard", NOBODY, PrologueScenes::walkAboard, PrologueScenes::arrived, 40),
            new Step("lifts_off", NOBODY, NOTHING, () -> MC.player.isPassenger(), 60),
            new Step("black", NOBODY, NOTHING, () -> !in(), 10),
            new Step("presents", NOBODY, NOTHING, () -> homecoming(), 90),
            new Step("flies_by", NOBODY, NOTHING, () -> true, 110),
            new Step("title", NOBODY, NOTHING, () -> true, 160),
            new Step("hall", NOBODY, NOTHING, () -> !homecoming() && MC.screen == null, 30),
            new Step("summary", NOBODY, NOTHING, () -> MC.screen != null, 60));

    private static boolean homecoming() {
        return MC.screen != null && MC.screen.getClass().getSimpleName().equals("HomecomingScreen");
    }

    private static int named(List<Step> steps, String name) {
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).name().equals(name)) return i;
        throw new IllegalStateException("no step " + name);
    }

    /** All of it; or, sent there by the command, from the step {@link #FROM} on. */
    private static List<Step> from() {
        if (FROM == 0) return ALL;
        List<Step> some = new ArrayList<>(List.of(ALL.getFirst(), new Step("sent_on", p -> run(p, "apoc_instance step " + Instances.of(p.server).of(p, PROLOGUE).orElseThrow().id() + " " + Math.min(FROM, 19)), NOTHING, () -> at == Math.min(FROM, 19) - 1, 60)));
        // By the surgery bed, where he would be: the way out of there begins at it.
        if (FROM > 19) some.add(new Step("sent_further", p -> {
            run(p, "apoc_instance step " + Instances.of(p.server).of(p, PROLOGUE).orElseThrow().id() + " " + FROM);
            JsonArray bed = ways().getAsJsonArray("bed").get(0).getAsJsonArray();
            Vec3 there = place(bed.get(0).getAsDouble(), ways().getAsJsonObject("things").getAsJsonArray("bed").get(1).getAsInt(), bed.get(1).getAsDouble());
            p.teleportTo(there.x, there.y, there.z);
        }, NOTHING, () -> at == FROM - 1, 60));
        some.addAll(ALL.subList(named(ALL, FROM > 19 ? "steps" : "to_guard"), ALL.size()));
        return some;
    }

    private static final Script SCRIPT = new Script("prologue", from(), PrologueScenes::look);
    /** Where he still has to walk to, in the template's blocks. */
    private static final List<double[]> WAY = new ArrayList<>();
    private static boolean hold, strike, sneak, search, shoot, turned, examine;
    private static boolean dragging;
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

    private static void stand() {
        WAY.clear();
        MC.setScreen(null);
    }

    /** The ways of these names, one after the other. */
    private static void walk(String... names) {
        stand();
        for (String name : names) for (JsonElement to : ways().getAsJsonArray(name)) WAY.add(new double[] {to.getAsJsonArray().get(0).getAsDouble(), to.getAsJsonArray().get(1).getAsDouble()});
    }

    /** Up the ramp, which comes down before him, to over the beacon. */
    private static void walkAboard() {
        JsonArray beacon = ways().getAsJsonObject("things").getAsJsonArray("beacon");
        stand();
        WAY.add(new double[] {beacon.get(0).getAsInt() + 0.5, beacon.get(2).getAsInt() + 0.5});
    }

    private static JsonObject ways;

    private static JsonObject ways() {
        if (ways == null) {
            try (Reader in = Files.newBufferedReader(MC.gameDirectory.toPath().resolve("street_walk.json"))) {
                ways = JsonParser.parseReader(in).getAsJsonObject();
            } catch (IOException e) {
                throw new UncheckedIOException("run apoc-instance/tools/street/build.py --shots first", e);
            }
        }
        return ways;
    }

    /** The use key on what is called so there. */
    private static void use(String thing) {
        JsonArray at = ways().getAsJsonObject("things").getAsJsonArray(thing);
        use(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt());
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
        stand();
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
        if (at == 20 && arrived() && clock % 40 == 0) tap("key.tacz.reload.desc");
        return at == 21;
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
        for (int slot = 0; slot < 9; slot++) if (MC.player.getInventory().getItem(slot).is(net.minecraft.tags.ItemTags.AXES)) MC.player.getInventory().selected = slot;
        if (it == null || it.distanceTo(MC.player) > 6) return;
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, it.getEyePosition());
        if (clock % 25 != 0 || it.distanceTo(MC.player) > 3.2) return;
        MC.gameMode.attack(MC.player, it);
        MC.player.swing(InteractionHand.MAIN_HAND);
    }
}
