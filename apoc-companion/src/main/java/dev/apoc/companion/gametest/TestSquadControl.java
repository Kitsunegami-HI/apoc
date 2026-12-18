package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.SquadControl;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-raid's squads, as far as the integrated screen asks them, for the GameTests (which run without it): squads of
 * players by UUID, the first leads; one invitation each. Every action is noted ({@link #CALLS}) and goes through as far
 * as these plain rules go (raid's own rules have their tests in raid). Only without apoc-raid; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSquadControl implements SquadControl {
    /** An action taken: which, by whom, about whom. */
    record Call(String what, UUID by, UUID about) {}

    static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    private static final Map<UUID, List<UUID>> SQUADS = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> INVITES = new ConcurrentHashMap<>();

    private TestSquadControl() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid")) ApocServices.provide(SquadControl.KEY, new TestSquadControl(), ApocCompanion.MODID);
    }

    /** {@code players} are one squad from now on, the first leading. */
    static void form(UUID... players) {
        List<UUID> squad = new CopyOnWriteArrayList<>(List.of(players));
        for (UUID p : players) SQUADS.put(p, squad);
    }

    /** Nobody is in a squad, nobody is invited, nothing was done. */
    static void reset() {
        SQUADS.clear();
        INVITES.clear();
        CALLS.clear();
    }

    /** The squad of {@code player} as the stand-in keeps it: online or not. */
    static List<UUID> squadOf(UUID player) {
        List<UUID> squad = SQUADS.get(player);
        return squad == null ? List.of() : List.copyOf(squad);
    }

    @Override
    public List<UUID> members(UUID player) {
        return squadOf(player);
    }

    @Override
    public Optional<Invitation> invitation(ServerPlayer player) {
        UUID from = INVITES.get(player.getUUID());
        return from == null ? Optional.empty() : Optional.of(new Invitation(from, 1200));
    }

    @Override
    public Outcome invite(ServerPlayer from, ServerPlayer to) {
        CALLS.add(new Call("invite", from.getUUID(), to.getUUID()));
        INVITES.put(to.getUUID(), from.getUUID());
        return Outcome.done(Component.literal("invited"));
    }

    @Override
    public Outcome accept(ServerPlayer player) {
        UUID from = INVITES.remove(player.getUUID());
        CALLS.add(new Call("accept", player.getUUID(), from != null ? from : player.getUUID()));
        if (from == null) return Outcome.no(Component.literal("no invitation"));
        leave(player.getUUID());
        List<UUID> squad = SQUADS.get(from);
        if (squad == null) form(from, player.getUUID());
        else {
            squad.add(player.getUUID());
            SQUADS.put(player.getUUID(), squad);
        }
        return Outcome.done(Component.literal("joined"));
    }

    @Override
    public Outcome decline(ServerPlayer player) {
        UUID from = INVITES.remove(player.getUUID());
        CALLS.add(new Call("decline", player.getUUID(), from != null ? from : player.getUUID()));
        return from == null ? Outcome.no(Component.literal("no invitation")) : Outcome.done(Component.literal("declined"));
    }

    @Override
    public Outcome leave(ServerPlayer player) {
        CALLS.add(new Call("leave", player.getUUID(), player.getUUID()));
        return leave(player.getUUID()) ? Outcome.done(Component.literal("left")) : Outcome.no(Component.literal("in none"));
    }

    @Override
    public Outcome kick(ServerPlayer leader, UUID member) {
        CALLS.add(new Call("kick", leader.getUUID(), member));
        List<UUID> squad = SQUADS.get(leader.getUUID());
        if (squad == null || !squad.getFirst().equals(leader.getUUID()) || member.equals(leader.getUUID()) || !squad.contains(member)) {
            return Outcome.no(Component.literal("not so"));
        }
        leave(member);
        return Outcome.done(Component.literal("put out"));
    }

    private static boolean leave(UUID player) {
        List<UUID> squad = SQUADS.remove(player);
        if (squad == null) return false;
        squad.remove(player);
        if (squad.size() < 2) new ArrayList<>(squad).forEach(SQUADS::remove);
        return true;
    }
}
