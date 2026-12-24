package dev.apoc.mobs.crow;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * A place for a crow to sit.
 *
 * @param block what it holds on to
 * @param foot  where its feet are, on the top of that block's shape
 * @param along which way the thing under it runs, if it is too narrow to stand along it: it sits across; null where it may
 *              turn as it likes
 * @param liked one of those it likes best ({@code #apoc_mobs:crow_perch}, or a foothold of its own)
 */
public record Perch(BlockPos block, Vec3 foot, @Nullable Direction.Axis along, boolean liked) {}
