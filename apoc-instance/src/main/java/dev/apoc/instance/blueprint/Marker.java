package dev.apoc.instance.blueprint;

import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;

/**
 * A named place in a building: a structure block in data mode whose text is the name and, if whoever comes out there is
 * to face some way, that way: {@code gate} or {@code gate south}. Generated, there is air.
 *
 * @param pos    the block one stands in there, from the building's lowest corner on
 * @param facing the way to face; null for no way in particular
 */
public record Marker(String name, BlockPos pos, @Nullable Direction facing) {
    static Marker read(String text, BlockPos pos, Rotation turned) {
        String[] words = text.trim().split("\\s+");
        Direction facing = words.length < 2 ? null : Direction.byName(words[1].toLowerCase(Locale.ROOT));
        return new Marker(words[0], pos, facing == null || facing.getAxis().isVertical() ? null : turned.rotate(facing));
    }

    public float yaw() {
        return facing == null ? 0 : facing.toYRot();
    }
}
