package dev.apoc.companion.rescue;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * How a hired companion is, past what her body says (design doc: companions, 倒下、待救和复活): well; waiting to be rescued
 * where she fell (待救); counted dead, in the ark's infirmary, waiting for her revival fee; or resting there after it, before
 * she may go out again. Kept with her hire ({@code recruit.Hires}), so it holds while she is not loaded.
 */
public enum Plight implements StringRepresentable {
    /** Well (as far as this goes: she may still be down, by her body). */
    FINE,
    /** 待救: her death called off; she lies where she fell until the map's next refresh, or until someone saves her. */
    AWAITING,
    /** Not saved by the refresh: she counts as dead, her things left in a corpse, and lies in the infirmary until her fee is paid. */
    INFIRMARY,
    /** Revived (her fee paid) or her rescue given up: up in the infirmary, resting until her time is over. */
    RESTING;

    public static final Codec<Plight> CODEC = StringRepresentable.fromEnum(Plight::values);

    /** Lying limp, a ragdoll on her clients: waiting to be rescued, or for her fee. */
    public boolean limp() {
        return this == AWAITING || this == INFIRMARY;
    }

    /** Past harm and out of everyone's way: nothing hurts her, nothing goes for her. */
    public boolean untouchable() {
        return limp();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
