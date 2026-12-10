package dev.apoc.ark;

import dev.apoc.lib.data.Milestones;
import net.minecraft.resources.ResourceLocation;

/** The firsts with the ark that a player gets an advancement for ({@link Milestones}). */
public final class ArkMilestones {
    /** Went down by the ferry, anywhere; and to a safehouse. */
    public static final ResourceLocation FERRY = ApocArk.id("ferry"), SAFEHOUSE = ApocArk.id("safehouse");
    /** Dropped by pod to a point of their choosing. */
    public static final ResourceLocation DROP_POD = ApocArk.id("drop_pod");
    /** Sent something to their warehouse from a delivery machine. */
    public static final ResourceLocation DELIVERY = ApocArk.id("delivery");
    /** Brought a companion, or livestock, aboard. */
    public static final ResourceLocation COMPANION = ApocArk.id("companion");

    private ArkMilestones() {}
}
