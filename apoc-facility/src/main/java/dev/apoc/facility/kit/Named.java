package dev.apoc.facility.kit;

import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A value of a block's state that is called in the game what it is called here, in small letters. */
public interface Named extends StringRepresentable {
    String name();

    @Override
    default String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** A look for all there are of a sort: {@code usual} is the one a block has when it is put down, wherever that is. */
    static <T extends Enum<T> & Named> Look<T> look(String property, T usual) {
        return new Look<>(EnumProperty.create(property, usual.getDeclaringClass()), usual, false);
    }
}
