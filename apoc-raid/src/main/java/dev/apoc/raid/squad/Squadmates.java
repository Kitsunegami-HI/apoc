package dev.apoc.raid.squad;

import dev.apoc.lib.service.SquadView;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.scores.PlayerTeam;

/** Whether two players are in one squad, when one of them may be offline (a corpse's owner, who filled a container). */
public final class Squadmates {
    private Squadmates() {}

    /**
     * Whether {@code viewer} is {@code other} or in their squad. An online {@code other} is asked through the lib's
     * {@link SquadView}; an offline one is matched by scoreboard team, through the name the server last knew them by.
     */
    public static boolean knows(ServerPlayer viewer, UUID other) {
        if (viewer.getUUID().equals(other)) return true;
        MinecraftServer server = viewer.server;
        ServerPlayer online = server.getPlayerList().getPlayer(other);
        if (online != null) return SquadView.get().sameSquad(viewer, online);
        PlayerTeam team = viewer.getTeam();
        GameProfileCache profiles = server.getProfileCache();
        if (team == null || profiles == null) return false;
        return profiles.get(other).map(p -> team.getPlayers().contains(p.getName())).orElse(false);
    }
}
