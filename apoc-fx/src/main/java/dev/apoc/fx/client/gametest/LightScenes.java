package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

/**
 * Development only: a corridor underground, lit by lamps of a colour and lamps that flicker ({@link LocalLights}). Blocks
 * of vanilla's that shine stand in for them: {@link #RED}, {@link #BROKEN} and {@link #WHITE}.
 */
final class LightScenes {
    private static final Logger LOG = LogUtils.getLogger();
    static final int WAIT = 40, TIMED_END = 160;
    private static final int TIMED_FROM = 50;
    private static final Block RED = Blocks.CRYING_OBSIDIAN, BROKEN = Blocks.SEA_LANTERN, WHITE = Blocks.GLOWSTONE;
    /** In the wall of the room beside the corridor, which has no door. */
    private static final int BESIDE = -1;
    private static boolean registered;
    private static int savedWidth, savedHeight, frameCap;
    private static boolean vsync;

    private LightScenes() {}

    static void clear() {
        LocalLights.hold(-1);
    }

    static void build(ServerLevel level) {
        room(level, 33, 38, 5, 14);
        room(level, 38, 42, 0, 21);
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand == null) return;
        stand.moveTo(40.5, -59, 13.5, 180, 0);
        stand.setShowArms(true);
        stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        level.addFreshEntity(stand);
    }

    private static void room(ServerLevel level, int x0, int x1, int z0, int z1) {
        for (BlockPos at : BlockPos.betweenClosed(x0, -60, z0, x1, -56, z1)) {
            int x = at.getX(), y = at.getY(), z = at.getZ();
            boolean wall = x == x0 || x == x1 || z == z0 || z == z1 || y == -60 || y == -56;
            Block of = !wall ? Blocks.AIR : z % 4 == 0 ? Blocks.GRAY_CONCRETE : y == -60 ? Blocks.DEEPSLATE_TILES : (x + y + z) % 5 == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS;
            level.setBlockAndUpdate(at, of.defaultBlockState());
        }
    }

    /** Hangs these lamps in the corridor, at so many blocks along it, and has the player look down it. */
    private static void lit(Map<Integer, Block> lamps) {
        if (!registered) {
            LocalLights.register(RED, state -> new LocalLight(0xFF3020, 0.92f, state.getLightEmission(), Flicker.STEADY, 0.6f));
            LocalLights.register(BROKEN, state -> new LocalLight(0xFFFFFF, 0, state.getLightEmission(), Flicker.FAULTY, 0.2f));
            LocalLights.register(WHITE, state -> LocalLight.plain(state.getLightEmission()));
            registered = true;
        }
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(18000);
            for (int z = 1; z < 21; z++) level.setBlockAndUpdate(new BlockPos(40, -56, z), lamps.getOrDefault(z, Blocks.STONE_BRICKS).defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(35, -56, 9), lamps.getOrDefault(BESIDE, Blocks.STONE_BRICKS).defaultBlockState());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                p.teleportTo(level, 40.5, -59.0, 2.5, 0, 4);
            }
        });
    }

    /** As vanilla has it. */
    static void white() {
        lit(Map.of(5, WHITE, 16, WHITE));
    }

    static void red() {
        lit(Map.of(5, RED, 12, RED, 19, RED));
    }

    /** A white one nearby, a red one further on. */
    static void mixed() {
        lit(Map.of(4, WHITE, 16, RED));
    }

    /** White; and red ones on the other side of the wall on the right, of which nothing is to be seen. */
    static void beside() {
        lit(Map.of(5, WHITE, 16, WHITE, BESIDE, RED));
    }

    static void brokenOn() {
        LocalLights.hold(0.8f);
        lit(Map.of(6, BROKEN, 19, RED));
    }

    static void brokenOut() {
        LocalLights.hold(0.05f);
        lit(Map.of(6, BROKEN, 19, RED));
    }

    static void timedStart() {
        Minecraft mc = Minecraft.getInstance();
        red();
        savedWidth = mc.getWindow().getWidth();
        savedHeight = mc.getWindow().getHeight();
        mc.getWindow().setWindowed(1920, 1080);
        vsync = mc.options.enableVsync().get();
        frameCap = mc.options.framerateLimit().get();
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
    }

    static void timedTick(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (t == TIMED_FROM) LocalLights.timer().start();
        if (t != TIMED_END) return;
        LOG.info("apoc-fx lamps timed at {}x{}: GPU time of {} lamps {}", mc.getMainRenderTarget().width, mc.getMainRenderTarget().height,
                LocalLights.shown(), FrameTimer.stats(LocalLights.timer().stop()));
        mc.options.enableVsync().set(vsync);
        mc.options.framerateLimit().set(frameCap);
        mc.getWindow().setWindowed(savedWidth, savedHeight);
    }
}
