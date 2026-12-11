package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.view.ViewPass;
import dev.apoc.fx.client.view.Views;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.slf4j.Logger;

/**
 * Development only: some woods at night, a house in them with a lit window and a torch by its door, and zombies, looked
 * at with the bare eye, by a torch and through the goggles ({@link Views}). To the east, where the moon is rising.
 */
public final class ViewScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** For everything to ease in; for the first, for the woods to arrive as well. */
    static final int WAIT = 70, FIRST_WAIT = 160, TIMED_END = 270;
    private static final int TIMED_FROM = 60, TIMED_HALF = 160, NIGHT = 14200, NOON = 6000;
    private static final int X = 100, GROUND = -61, Z = 100, YAW = -90, PITCH = -3;

    private ViewScenes() {}

    static void clear() {
        Views.hide();
        Views.darkness(false);
    }

    static void build(ServerLevel level) {
        for (int x = X - 14; x <= X + 70; x++) {
            for (int z = Z - 50; z <= Z + 50; z++) {
                int top = top(x, z);
                for (int y = GROUND; y < top; y++) put(level, x, y, z, Blocks.DIRT.defaultBlockState());
                int way = Math.floorMod(x * 734287 + z * 912271 + x * z * 31, 101);
                boolean path = Math.abs(z - (Z - (x - X) * 0.55)) < 1.3 && x < X + 12 && x > X;
                put(level, x, top, z, (path ? Blocks.DIRT_PATH : way < 6 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).defaultBlockState());
                if (path || x < X + 3) continue;
                // Nothing in the way of what there is to see.
                if (x < X + 14 && way == 51) continue;
                if (way > 78) put(level, x, top + 1, z, Blocks.SHORT_GRASS.defaultBlockState());
                else if (way == 50) put(level, x, top + 1, z, Blocks.POPPY.defaultBlockState());
                else if (way == 51) put(level, x, top + 1, z, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            }
        }
        house(level);
        tree(level, TreeFeatures.OAK, 10, 9);
        tree(level, TreeFeatures.BIRCH, 16, 13);
        tree(level, TreeFeatures.BIRCH, 24, -2);
        tree(level, TreeFeatures.SPRUCE, 27, -8);
        tree(level, TreeFeatures.OAK, 29, 8);
        tree(level, TreeFeatures.OAK, 36, 1);
        tree(level, TreeFeatures.SPRUCE, 38, 14);
        tree(level, TreeFeatures.SPRUCE, 41, -12);
        tree(level, TreeFeatures.BIRCH, 47, 6);
        tree(level, TreeFeatures.SPRUCE, 52, -3);
        tree(level, TreeFeatures.OAK, 14, -22);
        tree(level, TreeFeatures.SPRUCE, 22, 24);
    }

    /** Flat where the player stands and the house is; hills behind. */
    private static int top(int x, int z) {
        float hill = 1.6f * Mth.sin(x * 0.17f) + 1.4f * Mth.cos(z * 0.13f + x * 0.06f) + Math.max(0, x - X - 26) * 0.16f;
        float near = Mth.clamp((x - X - 20) / 8f, 0, 1);
        float beside = Mth.clamp((Math.abs(z - Z) - 18) / 8f, 0, 1);
        return GROUND + Math.max(0, Math.round(hill * Math.max(near, beside)));
    }

    /** Ahead on the left, its window and its door towards the player. */
    private static void house(ServerLevel level) {
        int x0 = X + 12, x1 = X + 18, z0 = Z - 13, z1 = Z - 6;
        for (BlockPos at : BlockPos.betweenClosed(x0 - 1, GROUND, z0 - 1, x1 + 1, GROUND + 5, z1 + 1)) {
            int x = at.getX(), y = at.getY() - GROUND, z = at.getZ();
            boolean within = x >= x0 && x <= x1 && z >= z0 && z <= z1;
            boolean wall = within && (x == x0 || x == x1 || z == z0 || z == z1), corner = (x == x0 || x == x1) && (z == z0 || z == z1);
            BlockState of = Blocks.AIR.defaultBlockState();
            if (y == 0) of = (within ? Blocks.SPRUCE_PLANKS : Blocks.GRASS_BLOCK).defaultBlockState();
            else if (y == 5) of = Blocks.DARK_OAK_SLAB.defaultBlockState();
            else if (y == 4) of = (wall ? Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, z == z0 || z == z1 ? Direction.Axis.X : Direction.Axis.Z)
                    : within ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : of);
            else if (corner) of = Blocks.OAK_LOG.defaultBlockState();
            else if (wall) of = (y == 1 ? Blocks.COBBLESTONE : Blocks.OAK_PLANKS).defaultBlockState();
            put(level, x, GROUND + y, z, of);
        }
        // The window is two wide and two high; the doorway, open, beside it.
        for (int z = z0 + 2; z <= z0 + 3; z++) {
            for (int y = 2; y <= 3; y++) {
                put(level, x0, GROUND + y, z, Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true));
            }
        }
        for (int y = 1; y <= 2; y++) put(level, x0, GROUND + y, z1 - 2, Blocks.AIR.defaultBlockState());
        put(level, x0 - 1, GROUND + 3, z1 - 1, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        put(level, x0 + 3, GROUND + 3, z0 + 3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        put(level, x1 - 1, GROUND + 2, z0 + 2, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        put(level, x1 - 1, GROUND + 2, z1 - 2, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        put(level, x1 - 1, GROUND + 1, z0 + 3, Blocks.BOOKSHELF.defaultBlockState());
        put(level, x1 - 1, GROUND + 1, z0 + 4, Blocks.CRAFTING_TABLE.defaultBlockState());
        // A fence along the way.
        for (int z = Z + 3; z <= Z + 6; z++) {
            put(level, X + 14, GROUND + 1, z, Blocks.SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.NORTH, z > Z + 3).setValue(FenceBlock.SOUTH, z < Z + 6));
        }
    }

    private static void tree(ServerLevel level, ResourceKey<ConfiguredFeature<?, ?>> kind, int ahead, int right) {
        int x = X + ahead, z = Z + right, y = top(x, z);
        put(level, x, y, z, Blocks.GRASS_BLOCK.defaultBlockState());
        put(level, x, y + 1, z, Blocks.AIR.defaultBlockState());
        level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(kind)
                .place(level, level.getChunkSource().getGenerator(), RandomSource.create(ahead * 31L + right), new BlockPos(x, y + 1, z));
    }

    private static void put(ServerLevel level, int x, int y, int z, BlockState of) {
        level.setBlock(new BlockPos(x, y, z), of, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** The player in the woods at this time, with zombies 8 and 20 blocks off (not by day: they burn); then {@code look}. */
    private static void look(int time, Runnable look) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        if (mc.getWindow().getWidth() != 1920) mc.getWindow().setWindowed(1920, 1080);
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(time);
            server.setDifficulty(Difficulty.NORMAL, true);
            for (Zombie z : level.getEntities(EntityType.ZOMBIE, any -> true)) z.discard();
            if (time != NOON) {
                zombie(level, 8, 1.5f);
                zombie(level, 20, -0.5f);
            }
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
                p.teleportTo(level, X + 0.5, GROUND + 1, Z + 0.5, YAW, PITCH);
            }
        });
        look.run();
    }

    private static void zombie(ServerLevel level, int ahead, float right) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        if (zombie == null) return;
        zombie.moveTo(X + 0.5 + ahead, top(X + ahead, Z + Mth.floor(right)) + 1, Z + 0.5 + right, 100, 0);
        zombie.setYBodyRot(100);
        zombie.setYHeadRot(100);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        level.addFreshEntity(zombie);
    }

    /** The player goes on looking there, whatever the mouse does. */
    static void tick(int t) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        player.setYRot(YAW);
        player.setXRot(PITCH);
    }

    /** As vanilla has it. */
    static void plain() {
        look(NIGHT, () -> {});
    }

    static void dark() {
        look(NIGHT, () -> Views.darkness(true));
    }

    /** Nothing is to be seen of the dark by day. */
    static void darkByDay() {
        look(NOON, () -> Views.darkness(true));
    }

    /** One of apoc-fx's own views, and the dark. */
    public static void through(String view) {
        look(NIGHT, () -> {
            Views.darkness(true);
            Views.show(ApocFx.id(view));
        });
    }

    /** The goggles with the most to them, then the torch. */
    static void timedStart() {
        through("old_binocular");
        Minecraft.getInstance().options.enableVsync().set(false);
        Minecraft.getInstance().options.framerateLimit().set(260);
    }

    static void timedTick(int t) {
        tick(t);
        if (t == TIMED_FROM || t == TIMED_HALF + 20) ViewPass.timer().start();
        if (t == TIMED_HALF) {
            report("goggles");
            Views.show(ApocFx.id("torch"));
        }
        if (t == TIMED_END) {
            report("torch");
            Minecraft.getInstance().options.enableVsync().set(true);
        }
    }

    private static void report(String what) {
        Minecraft mc = Minecraft.getInstance();
        LOG.info("apoc-fx view timed at {}x{}: GPU time of the {} {}; outside the drawing of the world the player has night vision: {}",
                mc.getMainRenderTarget().width, mc.getMainRenderTarget().height, what, FrameTimer.stats(ViewPass.timer().stop()),
                mc.player != null && mc.player.hasEffect(MobEffects.NIGHT_VISION));
    }
}
