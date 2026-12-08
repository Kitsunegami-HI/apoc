package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.net.DownedAllies;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the HUD is sent that the server works out: where downed squad mates are. The drawing itself is client-only. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class HudGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A player is told about downed squad mates (here a scoreboard team, apoc-raid being absent), and no one else. */
    @GameTest(template = EMPTY)
    public static void downedAlliesForTheSquad(GameTestHelper h) {
        ServerPlayer downed = survivor(h), mate = survivor(h), stranger = survivor(h);
        hurt(downed, downed.damageSources().magic(), 30);
        h.assertTrue(Bodies.of(downed).downed(), "the player did not go down");
        Scoreboard scoreboard = h.getLevel().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("apoc_medical_hud_" + downed.getScoreboardName());
        try {
            scoreboard.addPlayerToTeam(downed.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mate.getScoreboardName(), team);
            DownedAllies seen = DownedAllies.of(mate);
            h.assertTrue(seen.allies().size() == 1 && seen.allies().getFirst().name().equals(downed.getScoreboardName()),
                    "the squad mate is not told where the downed player is: " + seen);
            h.assertTrue(seen.allies().getFirst().secondsLeft() > 80, "the seconds left are wrong: " + seen);
            h.assertTrue(DownedAllies.of(stranger).allies().isEmpty(), "a stranger is told about another squad's downed player");
            h.assertTrue(DownedAllies.of(downed).allies().isEmpty(), "a downed player is told about themselves");
        } finally {
            scoreboard.removePlayerTeam(team);
        }
        leave(downed);
        leave(mate);
        leave(stranger);
        h.succeed();
    }
}
