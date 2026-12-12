package dev.apoc.ark.ferry;

import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.voyage.Voyages;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The ferry desk: using one aboard opens the ferry screen, with a button for each place the ferry flies to, and the
 * choice sends it there ({@link FerryBerth#depart}). Each desk sends off the ferry at the berth nearest it
 * ({@link FerryBerth#deskBerth}); one with no berth near enough says so.
 */
public final class FerryDesks {
    private FerryDesks() {}

    /** {@code player} used the desk at {@code desk}: opens the ferry screen on their client, if it has apoc-ark to show it. */
    public static void open(ServerPlayer player, BlockPos desk) {
        MinecraftServer server = player.server;
        Optional<LandingArea> area = LandingArea.current(server);
        boolean aboard = player.level().dimension().equals(ArkDimension.key());
        OptionalInt berth = aboard ? FerryBerth.deskBerth(server, desk) : OptionalInt.empty();
        if (berth.isEmpty() || area.isEmpty()) {
            player.displayClientMessage(Component.translatable("apoc_ark.ferry.no_berth"), true);
            return;
        }
        if (Voyages.underWay(server)) {
            player.displayClientMessage(Component.translatable("apoc_ark.voyage.no_deploy"), true);
            return;
        }
        if (player.connection == null || !player.connection.hasChannel(FerryPayloads.OpenFerryScreen.TYPE)) return;
        int number = FerryBerth.berths(server).size() > 1 ? berth.getAsInt() + 1 : 0;
        PacketDistributor.sendToPlayer(player, new FerryPayloads.OpenFerryScreen(desk, number, area.get(), Safehouses.underTheArk(server)));
    }

    /**
     * The player's choice on the ferry screen, for the ferry at the desk's berth as it is now. Ignored unless they stand
     * at a ferry desk aboard, which is looked at only once it is known to be near them, as {@link PodScreens#choose} does.
     */
    public static boolean choose(ServerPlayer player, FerryPayloads.FerryChoice choice) {
        BlockPos desk = choice.desk();
        Level level = player.level();
        if (!level.dimension().equals(ArkDimension.key())
                || !desk.getCenter().closerThan(player.position(), PodScreens.REACH)
                || !level.isLoaded(desk)
                || !level.getBlockState(desk).is(ArkBlocks.FERRY_DESK.get())) {
            player.displayClientMessage(Component.translatable("apoc_ark.ferry.too_far"), true);
            return false;
        }
        return FerryBerth.depart(player, FerryBerth.deskBerth(player.server, desk).orElse(-1), choice.to(), choice.target());
    }
}
