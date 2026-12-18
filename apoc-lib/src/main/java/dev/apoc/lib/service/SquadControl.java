package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * A player's squad as a screen shows it, and what he may do about it from there (design doc: companions, the integrated
 * screen): who is in it, the leader first; the invitation he holds; ask a player in, take the invitation up or turn it
 * down, leave, and, leading it, put someone out. Provided by apoc-raid, whose squads these are, by the same rules and
 * with the same words as its {@code /apoc_raid squad} commands. Without it there is no squad to show, and every action is
 * refused. On the server. Lib 1.25.0.
 *
 * <p>Who sorties with whom stays {@link SquadView}'s to answer; this is for a screen that lists and changes squads.
 */
public interface SquadControl {
    /** {@code player}'s squad, its members online or not, the leader first; empty when he is in none. */
    List<UUID> members(UUID player);

    /** The invitation {@code player} holds, if one is still open. */
    Optional<Invitation> invitation(ServerPlayer player);

    /** {@code from} asks {@code to} into his squad (one is founded when it is taken up, if he has none). */
    Outcome invite(ServerPlayer from, ServerPlayer to);

    /** {@code player} takes up the invitation he holds, leaving any squad he was in. */
    Outcome accept(ServerPlayer player);

    /** {@code player} turns down the invitation he holds. */
    Outcome decline(ServerPlayer player);

    /** {@code player} leaves his squad. */
    Outcome leave(ServerPlayer player);

    /** {@code leader} puts {@code member}, online or not, out of the squad he leads. */
    Outcome kick(ServerPlayer leader, UUID member);

    /**
     * An invitation into a squad.
     *
     * @param from      who asked
     * @param ticksLeft how long it stays open still
     */
    record Invitation(UUID from, int ticksLeft) {}

    /** How an action went: whether it was done, and what to tell the player (done or not). */
    record Outcome(boolean done, Component message) {
        public static Outcome done(Component message) {
            return new Outcome(true, message);
        }

        public static Outcome no(Component message) {
            return new Outcome(false, message);
        }
    }

    /** Without apoc-raid: no squads, and nothing to do about them. */
    SquadControl ABSENT = new SquadControl() {
        private static final Component NONE = Component.translatable("apoc.squad.none");

        @Override
        public List<UUID> members(UUID player) {
            return List.of();
        }

        @Override
        public Optional<Invitation> invitation(ServerPlayer player) {
            return Optional.empty();
        }

        @Override
        public Outcome invite(ServerPlayer from, ServerPlayer to) {
            return Outcome.no(NONE);
        }

        @Override
        public Outcome accept(ServerPlayer player) {
            return Outcome.no(NONE);
        }

        @Override
        public Outcome decline(ServerPlayer player) {
            return Outcome.no(NONE);
        }

        @Override
        public Outcome leave(ServerPlayer player) {
            return Outcome.no(NONE);
        }

        @Override
        public Outcome kick(ServerPlayer leader, UUID member) {
            return Outcome.no(NONE);
        }
    };
    ServiceKey<SquadControl> KEY = new ServiceKey<>(ApocLib.id("squad_control"), SquadControl.class, ABSENT);

    static SquadControl get() {
        return ApocServices.get(KEY);
    }
}
