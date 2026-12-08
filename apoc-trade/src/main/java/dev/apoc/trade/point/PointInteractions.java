package dev.apoc.trade.point;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.shelf.ShelfMenu;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Using the block at a trade point opens the point instead of the block (and instead of whatever the player holds), on
 * the server: the client knows nothing of points and is put right by the server. A use another mod already cancelled
 * (a downed player, say) never reaches here.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class PointInteractions {
    private PointInteractions() {}

    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        // Spectators look into blocks as vanilla lets them; they do not trade.
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        GlobalPos at = GlobalPos.of(event.getLevel().dimension(), event.getPos());
        Optional<TradePoints.Point> point = TradePoints.get(player.server).at(at);
        if (point.isEmpty()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        // Both hands are asked in turn; open once.
        if (event.getHand() == InteractionHand.MAIN_HAND) open(player, at, point.get());
    }

    static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        switch (point.kind()) {
            case RECYCLER -> RecyclerMenu.open(player, at, point);
            case SHELF -> ShelfMenu.open(player, at, point);
        }
    }
}
