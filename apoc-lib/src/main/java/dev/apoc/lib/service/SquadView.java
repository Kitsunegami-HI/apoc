package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Who sorties together. Provided by apoc-raid, which forms squads per sortie. Without it the scoreboard team stands in:
 * players on the same team are one squad.
 *
 * <p>A companion takes a place in her owner's squad (lib 1.24.0; who owns her: {@link CompanionQuery}).
 */
public interface SquadView {
    boolean sameSquad(Player a, Player b);

    /** The online members of {@code player}'s squad, the player included. */
    List<ServerPlayer> onlineSquad(ServerPlayer player);

    /**
     * Whether {@code a} and {@code b} sortie together, players or companions (lib 1.24.0): a companion someone owns counts
     * as one of her owner's squad, so she is with her owner, with his other companions, and with whoever he is with
     * ({@link #sameSquad(Player, Player)}, which needs her owner online). Anything else, a companion nobody owns among
     * them, is with itself alone.
     */
    default boolean sameSquad(Entity a, Entity b) {
        if (a == b) return true;
        UUID ownerA = squadOwner(a), ownerB = squadOwner(b);
        if (ownerA == null || ownerB == null) return false;
        if (ownerA.equals(ownerB)) return true;
        Player playerA = a instanceof Player p ? p : online(a, ownerA), playerB = b instanceof Player p ? p : online(b, ownerB);
        return playerA != null && playerB != null && sameSquad(playerA, playerB);
    }

    /**
     * How many more places {@code player}'s squad has (lib 1.24.0): its cap less its players and the companions they own,
     * online or not; a player in no squad counts as a squad of one. Without apoc-raid there is no cap.
     */
    default int room(ServerPlayer player) {
        return Integer.MAX_VALUE;
    }

    /** Whose squad {@code e} is of: a player's own, a companion's owner's; null for none. */
    private static @Nullable UUID squadOwner(Entity e) {
        return e instanceof Player ? e.getUUID() : CompanionQuery.get().ownerOf(e);
    }

    /** The player {@code id}, online, as {@code near} finds them. */
    private static @Nullable Player online(Entity near, UUID id) {
        MinecraftServer server = near.getServer();
        return server != null ? server.getPlayerList().getPlayer(id) : near.level().getPlayerByUUID(id);
    }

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
