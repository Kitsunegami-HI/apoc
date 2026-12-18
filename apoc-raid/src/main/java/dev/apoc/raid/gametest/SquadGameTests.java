package dev.apoc.raid.gametest;

import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.squad.RaidSquadView;
import dev.apoc.raid.squad.Squadmates;
import dev.apoc.raid.squad.Squads;
import java.util.Collections;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Squads (design doc: apoc-raid owns squads): invitations, leaving, the lib's SquadView, and corpses' and containers' use of them. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SquadGameTests {
    private static final String EMPTY = "gametest/empty";

    private SquadGameTests() {}

    private static void leaveAll(Squads squads, ServerPlayer... players) {
        for (ServerPlayer p : players) {
            squads.leave(p.getUUID());
            RaidTestPlayers.leave(p);
        }
    }

    /** Invite, accept, kick, leave; a squad left with one member is gone; the size cap holds. */
    @GameTest(template = EMPTY)
    public static void inviteAcceptKickLeave(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        try {
            h.assertFalse(squads.accept(b.getUUID(), 0, 4).ok(), "accepted without an invitation");
            h.assertFalse(squads.invite(a.getUUID(), a.getUUID(), 0, 4).ok(), "invited oneself");
            h.assertTrue(squads.invite(a.getUUID(), b.getUUID(), 0, 4).ok(), "could not invite");
            h.assertTrue(squads.squadOf(a.getUUID()).isEmpty(), "an invitation alone made a squad");
            h.assertFalse(squads.accept(b.getUUID(), Squads.INVITE_TICKS + 1, 4).ok(), "an invitation outlived its minute");
            squads.invite(a.getUUID(), b.getUUID(), 0, 4);
            h.assertTrue(squads.accept(b.getUUID(), 10, 4).ok(), "could not accept");
            h.assertTrue(squads.sameSquad(a.getUUID(), b.getUUID()), "a and b are not one squad");
            h.assertTrue(squads.squadOf(a.getUUID()).get().leader().equals(a.getUUID()), "the inviter does not lead");
            h.assertFalse(squads.sameSquad(a.getUUID(), c.getUUID()), "a stranger is in the squad");
            h.assertFalse(squads.invite(b.getUUID(), c.getUUID(), 0, 2).ok(), "invited past a cap of 2");
            squads.invite(b.getUUID(), c.getUUID(), 0, 4);
            h.assertTrue(squads.accept(c.getUUID(), 0, 4).ok(), "a member's invitation did not bring c into the squad");
            h.assertTrue(squads.sameSquad(a.getUUID(), c.getUUID()), "c joined some other squad");
            h.assertFalse(squads.kick(b.getUUID(), c.getUUID()).ok(), "a member who does not lead kicked someone");
            h.assertTrue(squads.kick(a.getUUID(), c.getUUID()).ok(), "the leader could not kick");
            h.assertTrue(squads.squadOf(c.getUUID()).isEmpty(), "the kicked player is still in a squad");
            h.assertTrue(squads.leave(a.getUUID()).ok(), "could not leave");
            h.assertTrue(squads.squadOf(b.getUUID()).isEmpty(), "a squad of one was kept");
        } finally {
            leaveAll(squads, a, b, c);
        }
        h.succeed();
    }

    /** apoc-raid provides the lib's SquadView: its squads first, the scoreboard team for players in none. */
    @GameTest(template = EMPTY)
    public static void providesSquadView(GameTestHelper h) {
        h.assertTrue(SquadView.get() == RaidSquadView.INSTANCE, "SquadView is " + SquadView.get());
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        PlayerTeam team = RaidTestPlayers.team(a, c);
        try {
            SquadView view = SquadView.get();
            h.assertTrue(view.sameSquad(a, c), "no squads: the scoreboard team does not count");
            h.assertFalse(view.sameSquad(a, b), "no squads: players on no common team are one squad");
            squads.invite(a.getUUID(), b.getUUID(), 0, 4);
            squads.accept(b.getUUID(), 0, 4);
            h.assertTrue(view.sameSquad(a, b), "squadmates are not one squad");
            h.assertFalse(view.sameSquad(a, c), "a player in a squad still counts their scoreboard team");
            h.assertTrue(view.onlineSquad(a).containsAll(List.of(a, b)) && view.onlineSquad(a).size() == 2, "online squad is " + view.onlineSquad(a));
        } finally {
            RaidTestPlayers.removeTeam(team, a.server);
            leaveAll(squads, a, b, c);
        }
        h.succeed();
    }

    /**
     * A companion takes a place in her owner's squad (lib 1.24.0, design doc: 算队友): with raid's cap of four, a squad of
     * two players one of whom owns two companions is full, so a third player cannot be asked in nor accept; an invitee who
     * brings companions needs room for them too; a squad of one with three companions is full. The lib's {@code room} says
     * the same.
     */
    @GameTest(template = EMPTY)
    public static void companionsTakePlaces(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        try {
            StandInCompanions.give(a.getUUID(), 3);
            h.assertTrue(squads.places(a.getUUID()) == 4 && SquadView.get().room(a) == 0, "him and three companions take " + squads.places(a.getUUID()) + " places");
            h.assertFalse(squads.invite(a.getUUID(), b.getUUID(), 0, 4).ok(), "asked a player into a squad of one with three companions");
            StandInCompanions.give(a.getUUID(), 2);
            h.assertTrue(squads.invite(a.getUUID(), b.getUUID(), 0, 4).ok(), "could not ask a player in with a place left");
            h.assertTrue(squads.accept(b.getUUID(), 0, 4).ok(), "could not take the last place");
            h.assertTrue(squads.places(b.getUUID()) == 4 && SquadView.get().room(b) == 0, "two players and two companions take " + squads.places(b.getUUID()) + " places");
            h.assertFalse(squads.invite(b.getUUID(), c.getUUID(), 0, 4).ok(), "asked a third player into a full squad");
            StandInCompanions.give(a.getUUID(), 1);
            h.assertTrue(squads.invite(b.getUUID(), c.getUUID(), 0, 4).ok(), "could not ask a third player in with a place left");
            StandInCompanions.give(c.getUUID(), 1);
            h.assertFalse(squads.accept(c.getUUID(), 0, 4).ok(), "accepted with a companion where there was a place for one");
            h.assertFalse(squads.sameSquad(a.getUUID(), c.getUUID()), "joined a squad without room");
        } finally {
            for (ServerPlayer p : List.of(a, b, c)) StandInCompanions.clear(p.getUUID());
            leaveAll(squads, a, b, c);
        }
        h.succeed();
    }

    /**
     * Admin commands want permission 2 each: the /apoc_raid root has no requirement (Brigadier keeps the first
     * registration's for a node registered twice), so a player at level 0 has squad and nothing else.
     */
    @GameTest(template = EMPTY)
    public static void adminCommandsNeedPermission(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            CommandSourceStack plain = player.createCommandSourceStack().withPermission(0);
            CommandSourceStack admin = player.createCommandSourceStack().withPermission(2);
            CommandNode<CommandSourceStack> root = server.getCommands().getDispatcher().getRoot().getChild(ApocRaid.MODID);
            h.assertTrue(root != null && root.canUse(plain), "/apoc_raid is closed to players");
            for (CommandNode<CommandSourceStack> child : root.getChildren()) {
                boolean forEveryone = child.getName().equals("squad");
                h.assertTrue(child.canUse(plain) == forEveryone, "/apoc_raid " + child.getName() + " open to level 0: " + child.canUse(plain));
                h.assertTrue(child.canUse(admin), "/apoc_raid " + child.getName() + " closed to admins");
            }
            h.assertTrue(server.getCommands().getDispatcher().parse("apoc_raid region add miasma 100", plain).getReader().canRead(),
                    "a level-0 player's region add parsed");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Decided item 21 with squads: a squadmate sees what the owner put in, even with the owner gone offline. */
    @GameTest(template = EMPTY)
    public static void squadmatesSeeOfflineOwnersItems(GameTestHelper h) {
        ServerPlayer owner = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer mate = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer stranger = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        try {
            squads.invite(owner.getUUID(), mate.getUUID(), 0, 4);
            squads.accept(mate.getUUID(), 0, 4);
            SearchState search = new SearchState();
            search.fill(Collections.nCopies(9, ItemStack.EMPTY), 1);
            search.place(0, new ItemStack(Items.STONE), owner.getUUID());
            RaidTestPlayers.leave(owner);
            h.assertTrue(Squadmates.knows(mate, owner.getUUID()), "an offline squadmate is not known");
            h.assertTrue(search.visibleTo(0, mate), "a squadmate does not see the offline owner's item");
            h.assertFalse(search.visibleTo(0, stranger), "a stranger sees the owner's item");
        } finally {
            squads.leave(owner.getUUID());
            leaveAll(squads, mate, stranger);
        }
        h.succeed();
    }
}
