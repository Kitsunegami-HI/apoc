package dev.apoc.facility.military;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Unified operational state shared by military lamps, terminals, beacons, sensors, and generators. */
public enum PowerState implements StringRepresentable {
    ON("on"),
    OFF("off"),
    BROKEN("broken");

    public static final EnumProperty<PowerState> STATE = EnumProperty.create("state", PowerState.class);

    private final String serialized;

    PowerState(String serialized) {
        this.serialized = serialized;
    }

    @Override
    public String getSerializedName() {
        return serialized;
    }
}
