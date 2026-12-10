package dev.apoc.facility.security;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.event.NoiseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Shared lookup and noise-posting helpers for security readers, exit buttons, doors, and shutters. */
public final class AccessTargetHelper {
    private AccessTargetHelper() {}

    /** Returns true if any {@link KeycardReaderBlock} within 2 blocks of {@code doorPos} currently holds an active lock. */
    public static boolean hasNearbyLockedReader(Level level, BlockPos doorPos) {
        for (BlockPos p : BlockPos.betweenClosed(doorPos.offset(-2, -1, -2), doorPos.offset(2, 2, 2))) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof KeycardReaderBlock
                    && level.getBlockEntity(p) instanceof SecurityLockBlockEntity be
                    && be.lock().isLocked()) {
                return true;
            }
        }
        return false;
    }

    /** Opens the explicit {@code linkedDoor} if present, otherwise all security doors/shutters within 2 blocks. */
    public static boolean openTargets(
            ServerLevel level,
            BlockPos devicePos,
            @Nullable BlockPos linkedDoor,
            int autoCloseSeconds,
            boolean relockOnSurge,
            @Nullable Entity actor) {
        List<BlockPos> targets = new ArrayList<>();
        if (linkedDoor != null) {
            targets.add(linkedDoor);
        } else {
            for (BlockPos p : BlockPos.betweenClosed(devicePos.offset(-2, -2, -2), devicePos.offset(2, 2, 2))) {
                BlockState st = level.getBlockState(p);
                if (st.getBlock() instanceof SecurityDoorBlock) {
                    BlockPos lower = SecurityDoorBlock.lowerPos(p, st);
                    if (!targets.contains(lower)) targets.add(lower.immutable());
                } else if (st.getBlock() instanceof SecurityShutterTopBlock) {
                    if (!targets.contains(p)) targets.add(p.immutable());
                }
            }
        }
        boolean anyOpened = false;
        for (BlockPos target : targets) {
            BlockState st = level.getBlockState(target);
            if (st.getBlock() instanceof SecurityDoorBlock door) {
                BlockPos lower = SecurityDoorBlock.lowerPos(target, st);
                door.openFromDevice(level, lower, level.getBlockState(lower), autoCloseSeconds, relockOnSurge, actor);
                anyOpened = true;
            } else if (st.getBlock() instanceof SecurityShutterTopBlock shutter) {
                shutter.openFromDevice(level, target, st, autoCloseSeconds, relockOnSurge, actor);
                anyOpened = true;
            }
        }
        return anyOpened;
    }

    public static void postAccessNoise(ServerLevel level, BlockPos pos, float loudness, ResourceLocation kind, @Nullable Entity actor) {
        if (loudness > 0f) {
            NoiseEvent.post(level, Vec3.atCenterOf(pos), loudness, kind, actor);
        }
    }

    public static int resolveAutoClose(int configured) {
        return configured >= 0 ? configured : FacilityConfig.defaultAutoCloseSeconds();
    }
}
