package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadView;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-raid's squads, as far as taking her on asks them, for her GameTests (which run without it): a squad is a scoreboard
 * team (as the lib's absent view has it), of at most {@link #CAP} places, its players' companions counted, as raid counts
 * them. Only without apoc-raid; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSquads implements SquadView {
    /** As raid's {@code maxSquadSize} by default. */
    static final int CAP = 4;

    private TestSquads() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid")) ApocServices.provide(SquadView.KEY, new TestSquads(), ApocCompanion.MODID);
    }

    @Override
    public boolean sameSquad(Player a, Player b) {
        return SquadView.ABSENT.sameSquad(a, b);
    }

    @Override
    public List<ServerPlayer> onlineSquad(ServerPlayer player) {
        return SquadView.ABSENT.onlineSquad(player);
    }

    @Override
    public int room(ServerPlayer player) {
        int taken = 0;
        for (ServerPlayer member : onlineSquad(player)) taken += 1 + CompanionQuery.get().companionsOf(member.getUUID()).size();
        return CAP - taken;
    }
}
