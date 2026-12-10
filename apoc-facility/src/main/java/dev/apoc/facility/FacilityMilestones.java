package dev.apoc.facility;

import dev.apoc.lib.data.Milestones;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** The firsts in military buildings that a player gets an advancement for ({@link Milestones}). */
public final class FacilityMilestones {
    /** Into one the world generated. */
    public static final ResourceLocation SITE = ApocFacility.id("site");
    /** Opened a locked room with its building's own key. */
    public static final ResourceLocation KEY = ApocFacility.id("key");
    /** Started a safehouse's generator, or repaired a broken one. */
    public static final ResourceLocation SAFEHOUSE = ApocFacility.id("safehouse"), REPAIR = ApocFacility.id("repair");

    private FacilityMilestones() {}

    public static void grant(Player player, ResourceLocation milestone) {
        if (player instanceof ServerPlayer p) Milestones.grant(p, milestone);
    }
}
