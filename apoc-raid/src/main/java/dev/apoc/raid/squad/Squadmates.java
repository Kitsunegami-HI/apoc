package dev.apoc.raid.squad;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.scores.PlayerTeam;

/** Whether two players are in one squad, when one of them may be offline (a corpse's owner, who filled a container). */
public final class Squadmates {
    private Squadmates() {}

    /**
     * Whether {@code viewer} is {@code other} or in their squad: by apoc-raid's {@link Squads} if either of them is in
     * one, otherwise by scoreboard team (an offline {@code other} through the name the server last knew them by), as
     * {@link RaidSquadView} answers for online players.
     */
    public static boolean knows(ServerPlayer viewer, UUID other) {
        if (viewer.getUUID().equals(other)) return true;
        MinecraftServer server = viewer.server;
        Squads squads = Squads.of(server);
        if (squads.squadOf(viewer.getUUID()).isPresent() || squads.squadOf(other).isPresent()) {
            return squads.sameSquad(viewer.getUUID(), other);
        }
        PlayerTeam team = viewer.getTeam();
        if (team == null) return false;
        ServerPlayer online = server.getPlayerList().getPlayer(other);
        if (online != null) return online.getTeam() == team;
        GameProfileCache profiles = server.getProfileCache();
        if (profiles == null) return false;
        return profiles.get(other).map(p -> team.getPlayers().contains(p.getName())).orElse(false);
    }
}
