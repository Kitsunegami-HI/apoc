package dev.apoc.trade.place;

import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Where a building is, in words: which way and about how far, from the player, or for one who is not down there from under the ark. */
public final class Bearings {
    /** The eight winds, from north round by east, as the language files have them. */
    private static final String[] WINDS = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};

    private Bearings() {}

    /** Where {@code site}, a building of {@code place}, is for {@code player} as things stand. */
    public static Component to(ServerPlayer player, Place place, Site site) {
        return switch (Places.stands(player.server, site)) {
            case GONE -> Component.translatable("apoc_trade.place.gone", place.name());
            case AWAY -> Component.translatable("apoc_trade.place.away", place.name());
            case HERE -> {
                if (site.contains(player.level(), player.blockPosition())) yield Component.translatable("apoc_trade.place.inside", place.name());
                if (player.level().dimension().equals(site.dimension())) yield way("apoc_trade.place.from_you", place, player.blockPosition(), site.middle());
                Optional<BlockPos> ark = ArkQuery.get().anchorage(player.server).map(GlobalPos::pos);
                yield way("apoc_trade.place.from_ark", place, ark.orElse(BlockPos.ZERO), site.middle());
            }
        };
    }

    private static Component way(String key, Place place, BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        return Component.translatable(key, place.name(), Component.translatable("apoc_trade.wind." + wind(dx, dz)), about(dx, dz));
    }

    /** The wind {@code dx} east and {@code dz} south of here. */
    static String wind(int dx, int dz) {
        // Clockwise from north, in eighths of a turn.
        double turn = Math.atan2(dx, -dz) / (2 * Math.PI) * WINDS.length;
        return WINDS[Math.floorMod((int) Math.round(turn), WINDS.length)];
    }

    /** How far, to ten blocks. */
    static int about(int dx, int dz) {
        return Math.max(10, 10 * (int) Math.round(Math.hypot(dx, dz) / 10));
    }
}
