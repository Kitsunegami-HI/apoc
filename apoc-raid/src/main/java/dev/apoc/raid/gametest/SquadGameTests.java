package dev.apoc.raid.gametest;

import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.squad.RaidSquadControl;
import dev.apoc.raid.squad.RaidSquadView;
import dev.apoc.raid.squad.Squadmates;
import dev.apoc.raid.squad.Squads;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.contents.TranslatableContents;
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
     * A player and one on-duty companion for every other place fill a squad (five by default: six places). An invitee needs
     * room for their own companions too, including those who went on duty after the invitation. By the configured cap: a run
     * folder keeps the one it was made with.
     */
    @GameTest(template = EMPTY)
    public static void companionsTakePlaces(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        try {
            int cap = RaidConfig.maxSquadSize();
            h.assertTrue(cap >= 4 && SquadView.get().room(a) == cap - 1, "the leader must occupy one of " + cap + " places");
            StandInCompanions.give(a.getUUID(), cap - 1);
            h.assertTrue(squads.places(a.getUUID()) == cap && SquadView.get().room(a) == 0, "a companion for every other place must fill the squad");
            h.assertFalse(squads.invite(a.getUUID(), b.getUUID(), 0, cap).ok(), "invited one too many");
            StandInCompanions.give(a.getUUID(), cap - 2);
            h.assertTrue(squads.invite(a.getUUID(), b.getUUID(), 0, cap).ok(), "could not ask a player in with a place left");
            h.assertTrue(squads.accept(b.getUUID(), 0, cap).ok(), "could not take the last place");
            h.assertTrue(squads.places(b.getUUID()) == cap && SquadView.get().room(b) == 0, "two players and their companions must fill the squad");
            h.assertFalse(squads.invite(b.getUUID(), c.getUUID(), 0, cap).ok(), "asked a third player into a full squad");
            StandInCompanions.give(a.getUUID(), cap - 3);
            h.assertTrue(squads.invite(b.getUUID(), c.getUUID(), 0, cap).ok(), "could not ask a third player in with a place left");
            StandInCompanions.give(c.getUUID(), 1);
            h.assertFalse(squads.accept(c.getUUID(), 0, cap).ok(), "accepted with a companion where there was a place for one");
            h.assertFalse(squads.sameSquad(a.getUUID(), c.getUUID()), "joined a squad without room");
        } finally {
            for (ServerPlayer p : List.of(a, b, c)) StandInCompanions.clear(p.getUUID());
            leaveAll(squads, a, b, c);
        }
        h.succeed();
    }

    /** The translation key an outcome's message is. */
    private static String key(SquadControl.Outcome outcome) {
        return outcome.message().getContents() instanceof TranslatableContents t ? t.getKey() : outcome.message().getString();
    }

    private static void done(GameTestHelper h, SquadControl.Outcome outcome, String what) {
        h.assertTrue(outcome.done(), what + ": " + key(outcome));
    }

    private static void refused(GameTestHelper h, SquadControl.Outcome outcome, String why, String what) {
        h.assertFalse(outcome.done(), what + " was done");
        h.assertTrue(key(outcome).equals("commands.apoc_raid.squad." + why), what + " was refused for " + key(outcome) + ", not " + why);
    }

    /**
     * apoc-raid provides the lib's SquadControl (1.25.0), the squad commands' rules: an invitation shows as held and can be
     * turned down (also by the new command) or taken up; the members come leader first; only the leader puts someone out,
     * even one who is offline; leaving, a squad of one is gone; nothing to accept, decline or leave is refused.
     */
    @GameTest(template = EMPTY)
    public static void squadControlDoesWhatTheCommandsDo(GameTestHelper h) {
        h.assertTrue(SquadControl.get() == RaidSquadControl.INSTANCE, "SquadControl is " + SquadControl.get());
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer c = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        SquadControl control = SquadControl.get();
        try {
            refused(h, control.decline(b), "accept.none", "declining nothing");
            refused(h, control.accept(b), "accept.none", "accepting nothing");
            refused(h, control.leave(b), "none", "leaving no squad");
            done(h, control.invite(a, b), "inviting");
            SquadControl.Invitation held = control.invitation(b).orElse(null);
            h.assertTrue(held != null && held.from().equals(a.getUUID()) && held.ticksLeft() > 0 && held.ticksLeft() <= Squads.INVITE_TICKS,
                    "b holds " + held);
            h.assertTrue(control.members(a.getUUID()).isEmpty(), "an invitation alone made a squad");
            done(h, control.decline(b), "declining");
            h.assertTrue(control.invitation(b).isEmpty() && squads.squadOf(b.getUUID()).isEmpty(), "declined, b still holds it or joined");
            done(h, control.invite(a, b), "inviting again");
            int ran = h.getLevel().getServer().getCommands().getDispatcher().execute("apoc_raid squad decline", b.createCommandSourceStack());
            h.assertTrue(ran == 1 && control.invitation(b).isEmpty(), "the decline command did not turn it down");
            done(h, control.invite(a, b), "inviting a third time");
            done(h, control.accept(b), "accepting");
            done(h, control.invite(b, c), "a member inviting");
            done(h, control.accept(c), "accepting a member's invitation");
            h.assertTrue(control.members(c.getUUID()).equals(List.of(a.getUUID(), b.getUUID(), c.getUUID())), "members are " + control.members(c.getUUID()));
            refused(h, control.kick(b, c.getUUID()), "kick.not_leader", "a member kicking");
            refused(h, control.kick(a, a.getUUID()), "kick.not_member", "the leader kicking himself");
            UUID cId = c.getUUID();
            RaidTestPlayers.leave(c);
            done(h, control.kick(a, cId), "kicking one who is offline");
            h.assertTrue(control.members(a.getUUID()).equals(List.of(a.getUUID(), b.getUUID())), "after the kick, members are " + control.members(a.getUUID()));
            done(h, control.leave(b), "leaving");
            h.assertTrue(control.members(a.getUUID()).isEmpty() && squads.squadOf(a.getUUID()).isEmpty(), "a squad of one was kept");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        } finally {
            leaveAll(squads, a, b, c);
        }
        h.succeed();
    }

    /**
     * What the commands refuse, the control refuses, for the same reason: oneself; anyone, while the squad or the invitee is
     * out on a sortie (decided item 27), inviting and accepting alike; a squad with no room, its companions on duty counted
     * (lib 1.25.0): one off duty takes no place, so her owner has room again.
     */
    @GameTest(template = EMPTY)
    public static void squadControlRefusesWhatTheCommandsRefuse(GameTestHelper h) {
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer b = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        SquadControl control = SquadControl.get();
        try {
            refused(h, control.invite(a, a), "invite.self", "inviting oneself");
            done(h, control.invite(a, b), "inviting");
            squads.setOut(a.getUUID(), true);
            refused(h, control.invite(a, b), "in_sortie", "inviting from a squad out on a sortie");
            refused(h, control.accept(b), "in_sortie", "accepting into a squad out on a sortie");
            h.assertTrue(squads.squadOf(b.getUUID()).isEmpty(), "joined a squad out on a sortie");
            squads.setOut(a.getUUID(), false);
            squads.setOut(b.getUUID(), true);
            refused(h, control.invite(a, b), "in_sortie", "inviting one out on a sortie");
            squads.setOut(b.getUUID(), false);
            int cap = RaidConfig.maxSquadSize();
            StandInCompanions.give(a.getUUID(), cap - 1);
            h.assertTrue(SquadView.get().room(a) == 0, "him and " + (cap - 1) + " companions on duty leave " + SquadView.get().room(a) + " places");
            refused(h, control.invite(a, b), "full", "inviting into a full squad");
            StandInCompanions.offDuty(a.getUUID(), 1);
            h.assertTrue(squads.places(a.getUUID()) == cap - 1 && SquadView.get().room(a) == 1, "one off duty, they take " + squads.places(a.getUUID()) + " places");
            done(h, control.invite(a, b), "inviting with a companion off duty");
            done(h, control.accept(b), "accepting the place she left");
            h.assertTrue(SquadView.get().room(b) == 0, "the squad has room " + SquadView.get().room(b));
        } finally {
            squads.setOut(a.getUUID(), false);
            squads.setOut(b.getUUID(), false);
            StandInCompanions.clear(a.getUUID());
            leaveAll(squads, a, b);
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
