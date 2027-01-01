package dev.apoc.companion.character;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * How a character is taken on (design doc: companions, 入队), her data's {@code "recruit"}: the one place that says which
 * way she joins, so a character's way can change by her data alone ({@link dev.apoc.companion.recruit.Recruiting} does
 * each). Others may still refuse any of them through lib's {@code PlayerActionEvent} ({@code apoc_companion:recruit}).
 */
public enum Recruitment implements StringRepresentable {
    /** Paid for at her stall while she keeps shop, as 千两 (the lead, 2026-12-18): her price, and her shop beside it. */
    HIRE,
    /**
     * Asked: she stands aboard the ark waiting for a captain, he talks to her, and she joins when he asks (the lead,
     * 2026-12-20: for now, as a test, until how each joins is decided).
     */
    ASK,
    /** Contract issued by the single shared reserve desk at Ark arrivals. */
    RESERVE;

    public static final Codec<Recruitment> CODEC = StringRepresentable.fromEnum(Recruitment::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
