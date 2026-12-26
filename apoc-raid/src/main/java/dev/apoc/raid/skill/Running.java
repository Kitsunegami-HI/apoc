package dev.apoc.raid.skill;

import dev.apoc.lib.service.Skills;
import dev.apoc.raid.sortie.Sorties;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Running (lib 1.55.0 {@link Skills}): what sprinting costs in food, the less for one who has run much; every metre of it on a
 * sortie is practice. From where vanilla takes it off ({@code ServerPlayerMixin}, {@code PlayerMixin}).
 */
public final class Running {
    /** What vanilla takes for a metre sprinted, as food exhaustion. */
    private static final float A_METRE = 0.1F;

    private Running() {}

    /** {@code player} has sprinted so far that it costs {@code exhaustion}; what it is to cost them. */
    public static float ran(ServerPlayer player, float exhaustion) {
        if (Sorties.current(player).active()) Skills.get().did(player, Skills.RUNNING, exhaustion / A_METRE);
        return cost(player, exhaustion);
    }

    /** What {@code exhaustion} of sprinting (a jump in a sprint, too) is to cost {@code player}. */
    public static float cost(Player player, float exhaustion) {
        return (float) (exhaustion * Skills.get().times(player, Skills.RUNNING, Skills.RUN_HUNGER));
    }
}
