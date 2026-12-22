package dev.apoc.anomaly.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Pictures of a structure that hangs in the air: each of its variants a good way from the next, so high over the flat
 * ground, and all that is told of it in its own cells, as its script prints them.
 *
 * @param lift how far its lowest layer is over the ground
 * @param at   where its corner is, from the yard's middle
 */
record Hanging(String id, int variant, int lift, BlockPos at) {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int APART = 120;

    static Hanging of(String id, int variant, int lift) {
        return new Hanging(id, variant, lift, new BlockPos(40 + APART * variant, lift, -24));
    }

    /** Puts it there; {@code ticks} later it is as it will stay. */
    Scene put(String name, int ticks, Vec3 from, Vec3 to) {
        return new Scene(name(name), level -> {
            level.setDayTime(6000);
            StructureTemplate template = template(level);
            BlockPos corner = corner();
            template.placeInWorld(level, corner, corner, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);
            look(level, from, to);
        }, ticks);
    }

    /** From {@code from} (one's feet) to {@code to}, both by its cells. */
    Scene view(String name, Vec3 from, Vec3 to) {
        return view(name, from, to, level -> {});
    }

    Scene view(String name, Vec3 from, Vec3 to, Consumer<ServerLevel> first) {
        return new Scene(name(name), level -> {
            first.accept(level);
            look(level, from, to);
        }, 50);
    }

    /** The player themselves goes up in the column over {@code foot}, looking up at first; a picture halfway, one at its top. */
    List<Scene> ride(double x, double z, int ticks, Vec3 to) {
        return List.of(
                new Scene(name("ride"), level -> {
                    Vec3 foot = new Vec3(x, -lift, z);
                    Moves.begin(level, world(foot));
                    look(level, foot, foot.add(0.8, 6, 0.4));
                    Moves.hold("goes up");
                }, ticks),
                new Scene(name("ride_up"), level -> {
                    Moves.hold("hangs at the top");
                    Vec3 eye = level.getServer().getPlayerList().getPlayers().getFirst().getEyePosition();
                    Vec3 way = world(to).subtract(eye);
                    Moves.look(yaw(way), pitch(way));
                }, 70));
    }

    private String name(String scene) {
        return variant + "_" + scene;
    }

    private BlockPos corner() {
        return at.offset(AnomalyScenes.X, AnomalyScenes.Y, AnomalyScenes.Z);
    }

    private Vec3 world(Vec3 cell) {
        return cell.add(Vec3.atLowerCornerOf(corner()));
    }

    private void look(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from.add(0, 1.62, 0));
        Vec3 stand = from.add(Vec3.atLowerCornerOf(at));
        AnomalyScenes.stand(level, stand.x, stand.y, stand.z, yaw(way), pitch(way));
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG);
    }

    private static float pitch(Vec3 way) {
        return (float) (-Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private StructureTemplate template(ServerLevel level) {
        return level.getStructureManager().get(ApocAnomaly.id(id + "_" + variant)).orElseThrow(() -> new IllegalStateException("no structure " + id + "_" + variant));
    }

    /** Logs what of it is not as it was built: what has dropped off, fallen or gone out. */
    void compare(ServerLevel level) {
        CompoundTag all = template(level).save(new CompoundTag());
        ListTag palette = all.contains("palettes") ? all.getList("palettes", Tag.TAG_LIST).getList(0) : all.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = all.getList("blocks", Tag.TAG_COMPOUND);
        int gone = 0;
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i);
            BlockState built = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(block.getInt("state")));
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            BlockState now = level.getBlockState(corner().offset(pos.getInt(0), pos.getInt(1), pos.getInt(2)));
            if (now.is(built.getBlock()) || built.isAir()) continue;
            if (++gone <= 20) LOG.warn("{}_{} at {}: {} is {} now", id, variant, pos, built, now);
        }
        LOG.info("{}_{}: {} of {} blocks are not as they were built", id, variant, gone, blocks.size());
    }
}
