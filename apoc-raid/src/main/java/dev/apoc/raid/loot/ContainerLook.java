package dev.apoc.raid.loot;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a loot container looks like (#86): one model each ({@code assets/apoc_raid/models/block/container/<look>.json},
 * drawn facing north), picked by the block state {@code look} on a block with more than one (a block state property
 * needs two values; the wall and large blocks have one look each so far). Which block it goes on fixes its
 * shape: the free-standing looks on {@link LootContainerBlock}, the wall ones on {@link WallContainerBlock}, the 2x2
 * ones on {@link LargeContainerBlock}. What it rolls is the block entity's {@code type}, apart from the look.
 *
 * <p>The box is the look's collision and outline in pixels, facing north (its front towards -z); the small ones are at
 * most 9 pixels high, so a player steps onto them, but for a nest's egg sac, and the wall one has no collision. The large crate's runs from its
 * main block (the front left one, seen from the front) to the right and back: -x and +z when facing north; each of its
 * four blocks draws its own quarter, {@code container/large_crate_<part>.json}.
 */
public enum ContainerLook implements StringRepresentable {
    CRATE("crate", 0, 0, 0, 16, 16, 16),
    LOCKER("locker", 0, 0, 0, 16, 16, 16),
    SUPPLY("supply", 0, 0, 0, 16, 16, 16),
    FILE_CABINET("file_cabinet", 0, 0, 0, 16, 16, 16),
    WEAPON_CRATE("weapon_crate", 0, 0, 0, 16, 16, 16),
    SAFE("safe", 0, 0, 0, 16, 16, 16),
    WRECKAGE("wreckage", 0, 0, 0, 16, 16, 16),
    SUITCASE("suitcase", 1, 0, 4, 15, 6, 12),
    SACK("sack", 3, 0, 3, 13, 9, 13),
    AMMO_BOX("ammo_box", 2, 0, 5, 14, 8, 11),
    EGG_SAC("egg_sac", 3, 0, 3, 13, 13, 13),
    FIRST_AID("first_aid", 3, 3, 12, 13, 13, 16),
    LARGE_CRATE("large_crate", -16, 0, 0, 16, 16, 32);

    /** The looks of the free-standing block. */
    public static final List<ContainerLook> FREE_STANDING = List.of(CRATE, LOCKER, SUPPLY, FILE_CABINET, WEAPON_CRATE, SAFE, WRECKAGE,
            SUITCASE, SACK, AMMO_BOX, EGG_SAC);
    /** The looks that hang on a wall. */
    public static final List<ContainerLook> WALL = List.of(FIRST_AID);
    /** The 2x2 looks. */
    public static final List<ContainerLook> LARGE = List.of(LARGE_CRATE);

    private final String name;
    private final double[] box;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    ContainerLook(String name, double x1, double y1, double z1, double x2, double y2, double z2) {
        this.name = name;
        this.box = new double[] {x1, y1, z1, x2, y2, z2};
        for (Direction facing : Direction.Plane.HORIZONTAL) shapes.put(facing, rotated(box, facing, 0, 0));
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** Its collision and outline facing {@code facing}, in its own block (for the large crate: from its main block). */
    public VoxelShape shape(Direction facing) {
        return shapes.get(facing);
    }

    /** Whether it fills its block: such looks hide their neighbours' faces and block light. */
    public boolean full() {
        return box[0] == 0 && box[1] == 0 && box[2] == 0 && box[3] == 16 && box[4] == 16 && box[5] == 16;
    }

    /** Its box facing {@code facing}, seen from the block {@code right} blocks right and {@code back} blocks back of the main one. */
    VoxelShape shapeFrom(Direction facing, int right, int back) {
        return rotated(box, facing, right, back);
    }

    /**
     * {@code box} (pixels, facing north) turned to {@code facing} about the block's centre, then moved as seen from the
     * block {@code right} to the right and {@code back} behind the one it is drawn from.
     */
    private static VoxelShape rotated(double[] box, Direction facing, int right, int back) {
        double x1 = box[0], z1 = box[2], x2 = box[3], z2 = box[5];
        // Facing north, right is -x and back is +z: shift the box the other way to see it from there.
        x1 += 16 * right;
        x2 += 16 * right;
        z1 -= 16 * back;
        z2 -= 16 * back;
        int turns = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        for (int i = 0; i < turns; i++) {
            // A quarter turn clockwise seen from above, as a block state's y = 90: (x, z) -> (16 - z, x).
            double nx1 = 16 - z2, nx2 = 16 - z1, nz1 = x1, nz2 = x2;
            x1 = nx1;
            x2 = nx2;
            z1 = nz1;
            z2 = nz2;
        }
        return Block.box(x1, box[1], z1, x2, box[4], z2);
    }
}
