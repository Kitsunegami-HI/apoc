package dev.apoc.anomaly.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

/**
 * For the pictures of what is dug into the ground deeper than the scenes' flat world is: a field of its own high over the
 * yard, a structure put into it, and places in that to look from and at, as the structure's own script writes them.
 */
final class DugScenes {
    private static final int HIGH = 64, WIDE = 34;

    /** Its lowest corner in the world. */
    private static BlockPos corner = BlockPos.ZERO;
    private static BlockPos size = BlockPos.ZERO;

    private DugScenes() {}

    /** How high the ground is there, over what most of it is: it is not level where these come to stand, either. */
    private static int rise(int x, int z) {
        return Mth.floor(1.2 * Math.sin(x * 0.13 + 0.5) + 1.3 * Math.sin(z * 0.11 - 0.7) + 0.5);
    }

    /** Puts {@code id} into a field, {@code depth} of its layers under the ground's top. */
    static void place(ServerLevel level, ResourceLocation id, int depth) {
        clear(level);
        StructureTemplate template = level.getStructureManager().get(id).orElseThrow(() -> new IllegalStateException("no structure " + id));
        int x = AnomalyScenes.X, y = AnomalyScenes.Y + HIGH, z = AnomalyScenes.Z;
        for (int a = -WIDE; a <= WIDE; a++) for (int c = -WIDE; c <= WIDE; c++) {
            int top = y + rise(a, c);
            for (int down = 0; down < 6; down++) set(level, new BlockPos(x + a, top - down, z + c), (down == 0 ? Blocks.GRASS_BLOCK : down < 4 ? Blocks.DIRT : Blocks.STONE).defaultBlockState());
            if (Math.floorMod(a * 31 + c * 17, 7) == 0) set(level, new BlockPos(x + a, top + 1, z + c), Blocks.SHORT_GRASS.defaultBlockState());
        }
        size = new BlockPos(template.getSize());
        corner = new BlockPos(x - size.getX() / 2, y + 1 - depth, z - size.getZ() / 2);
        template.placeInWorld(level, corner, corner, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);
    }

    private static void set(ServerLevel level, BlockPos p, BlockState state) {
        level.setBlock(p, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void clear(ServerLevel level) {
        discard(level);
        int x = AnomalyScenes.X, y = AnomalyScenes.Y + HIGH, z = AnomalyScenes.Z;
        for (BlockPos p : BlockPos.betweenClosed(x - WIDE, y - 50, z - WIDE, x + WIDE, y + 12, z + WIDE)) if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        discard(level);
        level.setDayTime(6000);
    }

    /** Those with others on them take these along: so not while going through them all. */
    private static void discard(ServerLevel level) {
        List<Entity> all = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e != null && !(e instanceof ServerPlayer)) all.add(e);
        all.forEach(Entity::discard);
    }

    /** Takes away everything of it on the {@code side} of {@code at}, and the ground there. */
    static void cut(ServerLevel level, Direction side, int at) {
        for (BlockPos p : BlockPos.betweenClosed(corner.offset(-WIDE, 0, -WIDE), corner.offset(size.getX() + WIDE, size.getY(), size.getZ() + WIDE))) {
            BlockPos own = p.subtract(corner);
            int along = side.getAxis() == Direction.Axis.X ? own.getX() : own.getZ();
            if ((along - at) * side.getAxisDirection().getStep() > 0 && !level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
    }

    /** From one place in it to another, as its script writes them; the eye is at the first. */
    static void look(ServerLevel level, double x, double y, double z, double toX, double toY, double toZ) {
        Vec3 to = new Vec3(toX - x, toY - y, toZ - z);
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90, pitch = (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(level, corner.getX() + x, corner.getY() + y - p.getEyeHeight(), corner.getZ() + z, yaw, pitch);
        }
    }

    /** Says in the log how high their eye is, as its script counts, which no picture of a place like another shows. */
    static void where(ServerLevel level, String doing) {
        level.getServer().getPlayerList().getPlayers().forEach(p -> LogUtils.getLogger().info("dug, {}: the eye is at {}", doing, p.getEyeY() - corner.getY()));
    }

    static Scene shot(String name, int wait, double x, double y, double z, double toX, double toY, double toZ) {
        return new Scene(name, level -> look(level, x, y, z, toX, toY, toZ), wait);
    }

    static Scene shot(String name, int wait, Consumer<ServerLevel> first, double x, double y, double z, double toX, double toY, double toZ) {
        return new Scene(name, level -> {
            first.accept(level);
            look(level, x, y, z, toX, toY, toZ);
        }, wait);
    }
}
