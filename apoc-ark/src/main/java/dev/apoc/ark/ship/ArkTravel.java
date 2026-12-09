package dev.apoc.ark.ship;

import dev.apoc.lib.attach.TravelPermit;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Taking players aboard: a travel permit from whoever sends them, then a teleport the dimension gate lets through. */
public final class ArkTravel {
    /** How long a permit to come aboard lasts: only for the trip that follows at once. */
    static final int PERMIT_TICKS = 100;

    private ArkTravel() {}

    /** Takes {@code player} to {@code spot} aboard, with a permit from {@code issuer}. False if they did not get there. */
    public static boolean bringAboard(ServerPlayer player, ArkState.Spot spot, ResourceLocation issuer) {
        ServerLevel ark = ArkDimension.level(player.server);
        if (ark == null) return false;
        if (player.level() != ark) TravelPermit.grant(player, ark.dimension(), PERMIT_TICKS, issuer);
        BlockPos pos = spot.pos();
        player.teleportTo(ark, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, Set.of(), spot.yaw(), 0);
        return player.level() == ark;
    }
}
