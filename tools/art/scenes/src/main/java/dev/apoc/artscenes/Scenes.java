package dev.apoc.artscenes;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Runs when the client starts with {@code -Dapoc.art.scenes} (the run configuration sets it): creates a superflat world,
 * builds a small stage of the magitech city's blocks (tuff, copper, calcite, amethyst), then for each pass sets up each
 * scene, waits, and saves {@code screenshots/apoc-art-<pass>-<scene>.png}. Quits when done.
 *
 * <ul>
 *   <li>{@code apoc.art.scenes}: {@code all}, or the scenes to take, comma separated.</li>
 *   <li>{@code apoc.art.packs}: the sample resource packs to take each scene under (file/apoc-art-A, -B, -C in
 *       run/resourcepacks), comma separated; empty for one pass with no pack, the art the mod jars ship.</li>
 *   <li>{@code apoc.art.tag}: that pass's name when there are no packs (say, {@code vanilla} or {@code complementary}).</li>
 * </ul>
 *
 * <p>The mods it photographs are looked up by id, so a missing jar leaves its scene empty rather than failing.
 */
@EventBusSubscriber(modid = ArtScenesMod.MODID, value = Dist.CLIENT)
public final class Scenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.art.scenes") != null;
    private static final List<String> WANTED = List.of(System.getProperty("apoc.art.scenes", "all").split(","));
    private static final String[] PACKS = System.getProperty("apoc.art.packs", "A,B,C").isBlank() ? new String[0]
            : System.getProperty("apoc.art.packs", "A,B,C").split(",");
    /** One pass per pack, or one pass with no pack. */
    private static final String[] VERSIONS = PACKS.length > 0 ? PACKS : new String[] {System.getProperty("apoc.art.tag", "main")};
    private static final int WARM_UP_TICKS = 100;
    /** Feet on the superflat ground (its grass top is at y = -61). */
    static final int GROUND = -60;
    /** Where scene props stand; cleared between scenes (the stage itself is outside it or rebuilt). */
    private static final AABB PROPS = new AABB(-9, GROUND, 2, 10, GROUND + 4, 11.0);

    /** What a scene shows; {@code gui} keeps the HUD on (and plays in survival). */
    record Scene(String name, int ticks, boolean gui, long time, double x, double z, float yaw, float pitch,
                 Consumer<ServerLevel> setup, Runnable client) {}

    /** Every apoc-medical item, in the order its creative tab lists them. */
    static final String[] MEDICAL = {"bandage", "herbal_dressing", "hemostatic_dressing", "tourniquet", "splint",
            "burn_dressing", "field_kit", "painkiller", "herbal_tea", "surgery_kit"};

    private enum Stage { TITLE, LOADING, WARMING, PACK, RELOADING, RUNNING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, version = -1, index = -1;
    private static CompletableFuture<Void> reload;
    private static final List<Scene> SCENES = new ArrayList<>();
    /** The HUD preview draws only while a scene asks for it. */
    static boolean hud;

    static String version() {
        return version >= 0 && version < VERSIONS.length ? VERSIONS[version] : "A";
    }

    static {
        SCENES.add(new Scene("infected_close", 30, false, 6000, 0.5, 3.9, 0, 4, level -> {
            mob(level, "apoc_mobs:shambler", -0.5, 6.5, 185);
            mob(level, "apoc_mobs:runner", 1.6, 6.5, 170);
        }, null));
        SCENES.add(new Scene("infected_night", 40, false, 18000, 0.5, 1.5, 0, 6, level -> {
            mob(level, "apoc_mobs:shambler", -1.2, 6.5, 195);
            mob(level, "apoc_mobs:runner", 1.8, 7.5, 160);
            mob(level, "apoc_mobs:shambler", -3.8, 8.5, 120);
            mob(level, "apoc_mobs:runner", 4.5, 9.0, 230);
        }, null));
        SCENES.add(new Scene("loot_container", 30, false, 6000, 0.5, 3.6, 0, 32, level -> {
            for (int x : new int[] {-2, 0, 2}) place(level, "apoc_raid:loot_container", x, 6, Direction.NORTH);
        }, null));
        // The pod stands two blocks tall on its base (#89); a base on its own shows the hatch on top.
        SCENES.add(new Scene("landing_pod", 40, true, 6000, 0.5, 1.2, 0, 12, level -> {
            pod(level, 1, 6, Direction.NORTH);
            pod(level, 4, 8, Direction.WEST);
            placeAt(level, "apoc_ark:landing_pod_base", -2, 0, 5, Map.of());
        }, null));
        // apoc-raid's container looks (#86): the full-block ones in a row, the small ones in front, the first-aid box
        // on the wall; the 2x2 crate at noon from the front and side, then from the back and the other side.
        SCENES.add(new Scene("containers", 40, false, 6000, 0.5, 0.6, 0, 18, level -> {
            String[] full = {"crate", "locker", "supply", "file_cabinet", "weapon_crate", "safe", "wreckage"};
            for (int i = 0; i < full.length; i++) container(level, 6 - 2 * i, 0, 6, full[i]);
            String[] small = {"suitcase", "sack", "ammo_box"};
            for (int i = 0; i < small.length; i++) container(level, 3 - 3 * i, 0, 3, small[i]);
            placeAt(level, "apoc_raid:wall_container", 0, 2, 10, Map.of("facing", "north"));
        }, null));
        SCENES.add(new Scene("large_crate_front", 60, false, 6000, 3.8, 1.5, 38.7f, 22, Scenes::largeCrate, null));
        SCENES.add(new Scene("large_crate_back", 60, false, 6000, -1.8, 8.5, -141.3f, 22, Scenes::largeCrate, null));
        // The large crate's other three facings, each seen from its front and one side.
        SCENES.add(new Scene("large_crate_east", 60, false, 6000, 4.5, 6.5, 113.2f, 22, l -> largeCrate(l, Direction.EAST), null));
        SCENES.add(new Scene("large_crate_south", 60, false, 6000, 0.5, 8.5, -156.8f, 22, l -> largeCrate(l, Direction.SOUTH), null));
        SCENES.add(new Scene("large_crate_west", 60, false, 6000, -1.5, 4.5, -66.8f, 22, l -> largeCrate(l, Direction.WEST), null));
        // The small looks as items in the world: in frames on the wall and lying on the floor.
        SCENES.add(new Scene("container_items_world", 40, false, 6000, 0.5, 4.0, 0, 18, Scenes::smallLooksInWorld, null));
        // Every container look as an item, in a chest screen.
        SCENES.add(new Scene("container_items", 20, true, 6000, 0.5, 1.5, 0, 6, level -> {}, Scenes::openContainerItems));
        // The corroded elites (decision 40) between the plain ones, by day and by night.
        SCENES.add(new Scene("elites_close", 30, false, 6000, 0.5, 3.2, 0, 4, level -> {
            mob(level, "apoc_mobs:shambler", -2.2, 6.5, 190);
            mob(level, "apoc_mobs:shambler_elite", -0.4, 6.5, 175);
            mob(level, "apoc_mobs:runner_elite", 1.4, 6.5, 185);
            mob(level, "apoc_mobs:runner", 3.2, 6.5, 170);
        }, null));
        SCENES.add(new Scene("elites_night", 40, false, 18000, 0.5, 1.5, 0, 6, level -> {
            mob(level, "apoc_mobs:shambler_elite", -1.2, 6.5, 195);
            mob(level, "apoc_mobs:runner_elite", 1.8, 7.5, 160);
            mob(level, "apoc_mobs:shambler", -3.8, 8.5, 120);
            mob(level, "apoc_mobs:runner", 4.5, 9.0, 230);
        }, null));
        SCENES.add(new Scene("hud", 40, true, 6000, 0.5, 1.5, 0, 6, level -> {
            mob(level, "apoc_mobs:shambler", -1.5, 8.5, 185);
            mob(level, "apoc_mobs:runner", 2.5, 9.5, 170);
            place(level, "apoc_raid:loot_container", 3, 6, Direction.NORTH);
        }, null));
        SCENES.add(new Scene("trade", 20, true, 6000, 0.5, 1.5, 0, 6, level -> {}, Scenes::openShelf));
        // The medical items in frames on the wall, the bandage in hand, the rest in the hotbar.
        SCENES.add(new Scene("medical_wall", 40, true, 6000, 0.5, 7.6, 0, 0, Scenes::frameMedical, null));
        SCENES.add(new Scene("medical_inventory", 20, true, 6000, 0.5, 1.5, 0, 6, level -> {}, Scenes::openMedical));
        SCENES.removeIf(s -> !WANTED.contains("all") && !WANTED.contains(s.name()));
    }

    private Scenes() {}

    // --- Scene props ---------------------------------------------------------------------------------------------------

    static ResourceLocation rl(String id) {
        return ResourceLocation.parse(id);
    }

    static void mob(ServerLevel level, String id, double x, double z, float yaw) {
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(rl(id))) {
            LOG.warn("apoc-art scenes: no entity {} (is its jar in run/mods?)", id);
            return;
        }
        Entity e = BuiltInRegistries.ENTITY_TYPE.get(rl(id)).create(level);
        if (!(e instanceof Mob mob)) return;
        mob.moveTo(x, GROUND, z, yaw, 0);
        mob.setYHeadRot(yaw);
        mob.yBodyRot = yaw;
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
    }

    static void place(ServerLevel level, String id, int x, int z, Direction facing) {
        if (!BuiltInRegistries.BLOCK.containsKey(rl(id))) {
            LOG.warn("apoc-art scenes: no block {} (is its jar in run/mods?)", id);
            return;
        }
        BlockState s = BuiltInRegistries.BLOCK.get(rl(id)).defaultBlockState();
        if (facing != null) {
            for (Property<?> p : s.getProperties()) {
                if (p.getName().equals("facing") && p instanceof DirectionProperty dp && dp.getPossibleValues().contains(facing)) {
                    s = s.setValue(dp, facing);
                }
            }
        }
        level.setBlockAndUpdate(new BlockPos(x, GROUND, z), s);
    }

    /** A block with the named properties set (values by their names), placed without updates so a half of a
     * two-block block stands even before its other half. */
    static void placeAt(ServerLevel level, String id, int x, int dy, int z, Map<String, String> props) {
        if (!BuiltInRegistries.BLOCK.containsKey(rl(id))) {
            LOG.warn("apoc-art scenes: no block {} (is its jar in run/mods?)", id);
            return;
        }
        BlockState s = BuiltInRegistries.BLOCK.get(rl(id)).defaultBlockState();
        for (Property<?> p : s.getProperties()) {
            if (props.containsKey(p.getName())) s = with(s, p, props.get(p.getName()));
        }
        level.setBlock(new BlockPos(x, GROUND + dy, z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }

    /** A loot container in the given look, facing north. */
    static void container(ServerLevel level, int x, int dy, int z, String look) {
        placeAt(level, "apoc_raid:loot_container", x, dy, z, Map.of("look", look, "facing", "north"));
    }

    /** apoc-raid's 2x2 crate facing north, its main block (part 0) at 1, 4: it runs to -x and +z from there. */
    static void largeCrate(ServerLevel level) {
        int[][] at = {{1, 4}, {0, 4}, {1, 5}, {0, 5}};
        for (int part = 0; part < 4; part++) {
            placeAt(level, "apoc_raid:large_container", at[part][0], 0, at[part][1], Map.of("facing", "north", "part", String.valueOf(part)));
        }
    }

    /** The 2x2 crate facing {@code facing}, its main block at 1, 5; the parts stand where apoc-raid's
     * LargeContainerBlock.partPos puts them (to the front's right, then back). */
    static void largeCrate(ServerLevel level, Direction facing) {
        BlockPos main = new BlockPos(1, GROUND, 5);
        for (int part = 0; part < 4; part++) {
            BlockPos p = main.relative(facing.getCounterClockWise(), part & 1).relative(facing.getOpposite(), part >> 1);
            placeAt(level, "apoc_raid:large_container", p.getX(), 0, p.getZ(),
                    Map.of("facing", facing.getSerializedName(), "part", String.valueOf(part)));
        }
    }

    /** Items a scene puts down on purpose, which the sweep for stray drops leaves alone. */
    static final String KEEP = "apoc_art_keep";

    /** A loot container item in the given look (the look rides on the item's block_state). */
    static ItemStack lootItem(String look) {
        ItemStack stack = stack("apoc_raid:loot_container", 1);
        if (!stack.isEmpty()) stack.set(DataComponents.BLOCK_STATE, new BlockItemStateProperties(Map.of("look", look)));
        return stack;
    }

    /** The small looks and the wall box: in frames on the back wall, and dropped on the floor in front of it. */
    static void smallLooksInWorld(ServerLevel level) {
        ItemStack[] items = {lootItem("suitcase"), lootItem("sack"), lootItem("ammo_box"), stack("apoc_raid:wall_container", 1),
                lootItem("crate")};
        for (int i = 0; i < items.length; i++) {
            if (items[i].isEmpty()) continue;
            ItemFrame frame = new ItemFrame(level, new BlockPos(2 - i, GROUND + 2, 10), Direction.NORTH);
            frame.setItem(items[i].copy(), false);
            level.addFreshEntity(frame);
            ItemEntity drop = new ItemEntity(level, 2.5 - i, GROUND + 0.1, 7.5, items[i].copy(), 0, 0, 0);
            drop.setNeverPickUp();
            drop.setUnlimitedLifetime();
            drop.addTag(KEEP);
            level.addFreshEntity(drop);
        }
    }

    /** Every container look as an item (a loot container's look rides on its block_state), with the wall and the
     * large containers after them. Client side only. */
    static void openContainerItems() {
        Minecraft mc = Minecraft.getInstance();
        SimpleContainer box = new SimpleContainer(27);
        String[] looks = {"crate", "locker", "supply", "file_cabinet", "weapon_crate", "safe", "wreckage", "suitcase", "sack", "ammo_box"};
        for (int i = 0; i < looks.length; i++) box.setItem(i, lootItem(looks[i]));
        box.setItem(10, stack("apoc_raid:wall_container", 1));
        box.setItem(11, stack("apoc_raid:large_container", 1));
        String[] vanilla = {"minecraft:chest", "minecraft:barrel", "minecraft:trapped_chest", "minecraft:ender_chest", "minecraft:shulker_box"};
        for (int i = 0; i < vanilla.length; i++) box.setItem(18 + i, stack(vanilla[i], 1));
        ChestMenu menu = ChestMenu.threeRows(1002, mc.player.getInventory(), box);
        mc.setScreen(new ContainerScreen(menu, mc.player.getInventory(), Component.literal("搜刮容器")));
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 4, 4);
    }

    /** apoc-ark's landing pod on its base: base, lower half, upper half. */
    static void pod(ServerLevel level, int x, int z, Direction facing) {
        String f = facing.getSerializedName();
        placeAt(level, "apoc_ark:landing_pod_base", x, 0, z, Map.of());
        placeAt(level, "apoc_ark:landing_pod", x, 2, z, Map.of("half", "upper", "facing", f));
        placeAt(level, "apoc_ark:landing_pod", x, 1, z, Map.of("half", "lower", "facing", f));
    }

    static ItemStack stack(String id, int count) {
        return BuiltInRegistries.ITEM.containsKey(rl(id)) ? new ItemStack(BuiltInRegistries.ITEM.get(rl(id)), count) : ItemStack.EMPTY;
    }

    /** The ten medical items in frames on the back wall, two rows of five either side of eye height (off the grates). */
    static void frameMedical(ServerLevel level) {
        for (int i = 0; i < MEDICAL.length; i++) {
            // Facing south, east is on the left: count x down so the first item is on the left.
            BlockPos pos = new BlockPos(2 - i % 5, GROUND + 3 - 2 * (i / 5), 10);
            ItemFrame frame = new ItemFrame(level, pos, Direction.NORTH);
            frame.setItem(stack("apoc_medical:" + MEDICAL[i], 1), false);
            level.addFreshEntity(frame);
        }
    }

    /** A chest screen with every medical item and some vanilla ones beside them, to compare. Client side only. */
    static void openMedical() {
        Minecraft mc = Minecraft.getInstance();
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < MEDICAL.length; i++) box.setItem(i < 5 ? i : i + 4, stack("apoc_medical:" + MEDICAL[i], i == 0 ? 3 : 1));
        String[] vanilla = {"minecraft:paper", "minecraft:potion", "minecraft:bread", "minecraft:honey_bottle", "minecraft:iron_ingot",
                "minecraft:string", "minecraft:stick", "minecraft:leather", "minecraft:glass_bottle"};
        for (int i = 0; i < vanilla.length; i++) box.setItem(18 + i, stack(vanilla[i], 1));
        ChestMenu menu = ChestMenu.threeRows(1001, mc.player.getInventory(), box);
        mc.setScreen(new ContainerScreen(menu, mc.player.getInventory(), Component.literal("医疗物品")));
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 4, 4);
    }

    static ItemStack icon(String name) {
        return stack(ArtScenesMod.MODID + ":trade_" + name, 1);
    }

    /** A shelf screen as apoc-trade lays it out, with the sample icons in its locked slots. Client side only. */
    static void openShelf() {
        Minecraft mc = Minecraft.getInstance();
        SimpleContainer box = new SimpleContainer(27);
        ItemStack[] goods = {stack("minecraft:bread", 3), stack("apoc_medical:bandage", 2), stack("apoc_medical:painkiller", 1),
                stack("minecraft:iron_ingot", 4), stack("apoc_medical:tourniquet", 1), stack("minecraft:torch", 16),
                stack("minecraft:cooked_beef", 2), icon("unavailable"), icon("missing")};
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        String[] row2 = {"point", "info", "sell", "filler", "filler", "filler", "filler", "filler", "filler"};
        for (int i = 0; i < 9; i++) box.setItem(9 + i, icon(row2[i]));
        String[] row3 = {"balance", "filler", "filler", "previous", "restock", "next", "filler", "filler", "filler"};
        for (int i = 0; i < 9; i++) box.setItem(18 + i, icon(row3[i]));
        ChestMenu menu = ChestMenu.threeRows(1000, mc.player.getInventory(), box);
        mc.setScreen(new ContainerScreen(menu, mc.player.getInventory(), Component.literal("货架 · 配给")));
        // The cursor off every slot, so no tooltip or highlight.
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 4, 4);
    }

    // --- The stage --------------------------------------------------------------------------------------------------

    /** Paved ground and a back wall of the magitech city, built once. */
    static void buildStage(ServerLevel level) {
        Block[] floor = {Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF, Blocks.TUFF, Blocks.TUFF_BRICKS, Blocks.GRAVEL, Blocks.CHISELED_TUFF};
        for (int x = -14; x <= 14; x++) {
            for (int z = -4; z <= 20; z++) {
                int h = Math.floorMod(x * 73856093 ^ z * 19349663, 97);
                Block b = h < 30 ? floor[0] : h < 52 ? floor[1] : h < 70 ? floor[2] : h < 84 ? floor[3] : h < 93 ? floor[4] : floor[5];
                level.setBlockAndUpdate(new BlockPos(x, GROUND - 1, z), b.defaultBlockState());
            }
        }
        for (int x = -9; x <= 9; x++) {
            for (int y = 0; y < 6; y++) {
                BlockPos p = new BlockPos(x, GROUND + y, 11);
                BlockState s = Blocks.TUFF_BRICKS.defaultBlockState();
                if (Math.abs(x) == 9 || Math.abs(x) == 5) s = Blocks.CALCITE.defaultBlockState();
                else if (y == 5) s = Blocks.POLISHED_TUFF.defaultBlockState();
                else if (y == 2 && (x == -7 || x == 7 || x == -2 || x == 2)) s = Blocks.WEATHERED_COPPER_GRATE.defaultBlockState();
                else if (y == 0) s = Blocks.CHISELED_TUFF_BRICKS.defaultBlockState();
                // A ruined top edge.
                if (y >= 4 && Math.floorMod(x * 31, 7) < 2) s = Blocks.AIR.defaultBlockState();
                level.setBlockAndUpdate(p, s);
            }
        }
        // Lamps: two lit copper bulbs in the wall, an amethyst growth at its foot.
        for (int x : new int[] {-5, 5}) {
            level.setBlockAndUpdate(new BlockPos(x, GROUND + 3, 10),
                    Blocks.WAXED_EXPOSED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, true));
        }
        level.setBlockAndUpdate(new BlockPos(-8, GROUND, 10), Blocks.AMETHYST_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(-8, GROUND + 1, 10), Blocks.AMETHYST_CLUSTER.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(8, GROUND, 9), Blocks.CUT_COPPER.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(7, GROUND, 9), Blocks.EXPOSED_CUT_COPPER_SLAB.defaultBlockState());
    }

    // --- The run ------------------------------------------------------------------------------------------------------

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
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        buildStage(server.overworld());
                        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.teleportTo(server.overworld(), 0.5, GROUND, 1.5, 0, 6);
                    });
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                // Under Iris, blocks placed in the first second in a world can stay undrawn: rebuild every chunk once
                // the stage stands, and give the rebuild time.
                if (++ticks == WARM_UP_TICKS / 2) mc.levelRenderer.allChanged();
                if (ticks >= WARM_UP_TICKS) stage = Stage.PACK;
            }
            case PACK -> {
                version++;
                if (version >= VERSIONS.length) {
                    stage = Stage.DONE;
                    LOG.info("apoc-art scenes done: pictures in {}", mc.gameDirectory.toPath().resolve("screenshots"));
                    mc.stop();
                    return;
                }
                if (PACKS.length > 0) {
                    selectPack(mc, VERSIONS[version]);
                } else {
                    reload = CompletableFuture.completedFuture(null);
                }
                stage = Stage.RELOADING;
                ticks = 0;
            }
            case RELOADING -> {
                if (reload.isDone() && ++ticks >= 40) {
                    index = -1;
                    next(mc);
                }
            }
            case RUNNING -> {
                if (++ticks % 5 == 0) {
                    // Drops from the blocks cleared for this scene can come later than the clear: keep sweeping.
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> server.overworld().getEntities((Entity) null, PROPS.inflate(4),
                            e -> e instanceof ItemEntity && !e.getTags().contains(KEEP)).forEach(Entity::discard));
                }
                if (ticks >= SCENES.get(index).ticks()) {
                    mc.getToasts().clear();
                    mc.gui.getChat().clearMessages(false);
                    stage = Stage.SHOOT;
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-art-" + version() + "-" + SCENES.get(index).name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-art scene {}: {}", name, m.getString()));
        next(mc);
    }

    private static void selectPack(Minecraft mc, String v) {
        PackRepository repo = mc.getResourcePackRepository();
        repo.reload();
        String want = "file/apoc-art-" + v;
        if (!repo.getAvailableIds().contains(want)) LOG.warn("apoc-art scenes: no pack {} in run/resourcepacks", want);
        List<String> ids = new ArrayList<>(repo.getSelectedIds());
        ids.removeIf(id -> id.startsWith("file/apoc-art-"));
        ids.add(want);
        repo.setSelected(ids);
        LOG.info("apoc-art scenes: packs {}", repo.getSelectedIds());
        reload = mc.reloadResourcePacks();
    }

    private static void next(Minecraft mc) {
        if (mc.screen != null) mc.setScreen(null);
        hud = false;
        index++;
        ticks = 0;
        if (index >= SCENES.size()) {
            stage = Stage.PACK;
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-art scene {} {}", version(), scene.name());
        mc.options.hideGui = !scene.gui();
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(scene.time());
            BlockPos.betweenClosed(-9, GROUND, 2, 9, GROUND + 3, 10).forEach(p -> {
                if (!level.getBlockState(p).isAir() && !level.getBlockState(p).is(Blocks.AMETHYST_BLOCK)
                        && !level.getBlockState(p).is(Blocks.AMETHYST_CLUSTER) && !level.getBlockState(p).is(Blocks.CUT_COPPER)
                        && !level.getBlockState(p).is(Blocks.EXPOSED_CUT_COPPER_SLAB) && p.getZ() < 10) {
                    level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                }
            });
            // After the blocks: clearing a container drops what it held, and those drops go too.
            level.getEntities((Entity) null, PROPS, e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
            scene.setup().accept(level);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setGameMode(scene.gui() ? GameType.SURVIVAL : GameType.CREATIVE);
                p.getAbilities().flying = false;
                p.teleportTo(level, scene.x(), GROUND, scene.z(), scene.yaw(), scene.pitch());
                if (scene.gui()) stockHotbar(p, scene.name());
            }
        });
        if (scene.gui()) hud = scene.name().equals("hud");
        stage = Stage.RUNNING;
        if (scene.client() != null) scene.client().run();
    }

    /** The medical samples first, then vanilla items to compare them with; or, for the medical scenes, nine medical items. */
    static void stockHotbar(ServerPlayer p, String scene) {
        String[] ids = scene.startsWith("medical") ? java.util.Arrays.stream(MEDICAL).limit(9).map(n -> "apoc_medical:" + n).toArray(String[]::new)
                : scene.startsWith("landing_pod") ? new String[] {"apoc_ark:landing_pod", "apoc_ark:landing_pod_base", "minecraft:lodestone",
                "minecraft:respawn_anchor", "minecraft:lantern", "minecraft:copper_bulb", "minecraft:calcite", "minecraft:amethyst_shard", "minecraft:compass"}
                : new String[] {"apoc_medical:bandage", "apoc_medical:tourniquet", "apoc_medical:painkiller", "minecraft:bread",
                "minecraft:iron_sword", "minecraft:potion", "minecraft:torch", "minecraft:compass", "minecraft:copper_ingot"};
        for (int i = 0; i < ids.length; i++) p.getInventory().setItem(i, stack(ids[i], i == 0 ? 3 : 1));
        p.getInventory().selected = 0;
        p.inventoryMenu.broadcastChanges();
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-art-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_SHOWDEATHMESSAGES).set(false, null);
        rules.getRule(GameRules.RULE_SENDCOMMANDFEEDBACK).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
