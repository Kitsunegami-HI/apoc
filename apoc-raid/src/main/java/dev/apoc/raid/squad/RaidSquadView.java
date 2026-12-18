package dev.apoc.raid.squad;

import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.RaidConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * apoc-raid's {@link SquadView}: its own {@link Squads}. A player in no squad falls back to the scoreboard team, as the
 * lib's absent implementation does; a player in a squad is matched by squad alone. A companion is matched as her owner
 * (the lib's default {@code sameSquad(Entity, Entity)}), and takes a place in his squad ({@link #room}).
 */
public final class RaidSquadView implements SquadView {
    public static final RaidSquadView INSTANCE = new RaidSquadView();

    private RaidSquadView() {}

    @Override
    public boolean sameSquad(Player a, Player b) {
        if (a == b || a.getUUID().equals(b.getUUID())) return true;
        MinecraftServer server = a.getServer();
        if (server == null) return SquadView.ABSENT.sameSquad(a, b);
        Squads squads = Squads.of(server);
        if (squads.squadOf(a.getUUID()).isPresent() || squads.squadOf(b.getUUID()).isPresent()) {
            return squads.sameSquad(a.getUUID(), b.getUUID());
        }
        return SquadView.ABSENT.sameSquad(a, b);
    }

    /** Raid's cap ({@code maxSquadSize}) less the places the player's squad takes up, its companions counted (lib 1.24.0). */
    @Override
    public int room(ServerPlayer player) {
        return RaidConfig.maxSquadSize() - Squads.of(player.server).places(player.getUUID());
    }

    @Override
    public List<ServerPlayer> onlineSquad(ServerPlayer player) {
        Squads.Squad squad = Squads.of(player.server).squadOf(player.getUUID()).orElse(null);
        if (squad == null) return SquadView.ABSENT.onlineSquad(player);
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID member : squad.members()) {
            ServerPlayer online = player.server.getPlayerList().getPlayer(member);
            if (online != null) out.add(online);
        }
        return out;
    }
}
