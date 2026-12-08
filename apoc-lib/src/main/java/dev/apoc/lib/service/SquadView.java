package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Who sorties together. Provided by apoc-raid, which forms squads per sortie. Without it the scoreboard team stands in:
 * players on the same team are one squad.
 */
public interface SquadView {
    boolean sameSquad(Player a, Player b);

    /** The online members of {@code player}'s squad, the player included. */
    List<ServerPlayer> onlineSquad(ServerPlayer player);

    SquadView ABSENT = new SquadView() {
        @Override
        public boolean sameSquad(Player a, Player b) {
            if (a == b) return true;
            PlayerTeam team = a.getTeam();
            return team != null && team == b.getTeam();
        }

        @Override
        public List<ServerPlayer> onlineSquad(ServerPlayer player) {
            PlayerTeam team = player.getTeam();
            if (team == null) return List.of(player);
            return player.server.getPlayerList().getPlayers().stream().filter(p -> p.getTeam() == team).toList();
        }
    };
    ServiceKey<SquadView> KEY = new ServiceKey<>(ApocLib.id("squad"), SquadView.class, ABSENT);

    static SquadView get() {
        return ApocServices.get(KEY);
    }
}
