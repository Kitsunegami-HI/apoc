package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadView;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-raid's squads, as far as taking her on and the integrated screen ask them, for her GameTests (which run without
 * it): a squad is the {@link TestSquadControl} squad a player is in, or else his scoreboard team (as the lib's absent view
 * has it), of at most {@link #CAP} places, its players' companions on duty counted, as raid counts them. Only without
 * apoc-raid; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSquads implements SquadView {
    /** Deliberately use a four-place squad for boundary tests. */
    static final int CAP = 4;

    private TestSquads() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid")) ApocServices.provide(SquadView.KEY, new TestSquads(), ApocCompanion.MODID);
    }

    @Override
    public boolean sameSquad(Player a, Player b) {
        List<UUID> squad = TestSquadControl.squadOf(a.getUUID());
        if (!squad.isEmpty() || !TestSquadControl.squadOf(b.getUUID()).isEmpty()) return a == b || squad.contains(b.getUUID());
        return SquadView.ABSENT.sameSquad(a, b);
    }

    @Override
    public List<ServerPlayer> onlineSquad(ServerPlayer player) {
        List<UUID> squad = TestSquadControl.squadOf(player.getUUID());
        if (squad.isEmpty()) return SquadView.ABSENT.onlineSquad(player);
        return squad.stream().map(id -> player.server.getPlayerList().getPlayer(id)).filter(java.util.Objects::nonNull).toList();
    }

    @Override
    public int room(ServerPlayer player) {
        List<UUID> squad = TestSquadControl.squadOf(player.getUUID());
        List<UUID> members = squad.isEmpty() ? onlineSquad(player).stream().map(ServerPlayer::getUUID).toList() : squad;
        int taken = 0;
        for (UUID member : members) taken += 1 + CompanionQuery.get().onDutyOf(member).size();
        return CAP - taken;
    }
}
