package dev.apoc.companion.hub;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.Wallet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Builds the {@link HubView} one player's integrated screen shows: his squad from the lib's {@link SquadControl} (apoc-raid's
 * squads; without one, the squad {@link SquadView} gives him: his scoreboard team, online), each player's companions from
 * the lib's {@link CompanionQuery}, kept only on duty unless they are his; his own companions as the world's
 * {@link Hires} and, where she is loaded, she herself tell.
 */
public final class HubViews {
    /** How near she must be for her equipment screen (blocks), as the screen keeps to. */
    public static final double REACH = 8;

    private HubViews() {}

    public static HubView build(ServerPlayer player) {
        MinecraftServer server = player.server;
        SquadControl control = SquadControl.get();
        CompanionQuery companions = CompanionQuery.get();
        List<UUID> members = control.members(player.getUUID());
        UUID leader = members.isEmpty() ? null : members.getFirst();
        if (members.isEmpty()) members = teamOf(player);
        List<HubView.Member> squad = new ArrayList<>();
        for (UUID id : members) {
            squad.add(playerRow(server, id, id.equals(leader)));
            boolean his = id.equals(player.getUUID());
            for (UUID companion : companions.companionsOf(id)) {
                boolean onDuty = companions.onDuty(companion);
                // One waiting to be rescued takes no place, but her squad mates are to know where she lies.
                // Her row says her owner's switch: waiting, in the infirmary or resting, her state says why she takes no place.
                Hires.Hire hire = Hires.of(server).of(companion).orElse(null);
                if (his || onDuty || hire != null && hire.plight() == Plight.AWAITING) {
                    squad.add(companionRow(server, companion, id, his, hire != null ? hire.onDuty() : onDuty));
                }
            }
        }
        boolean squads = ApocServices.present(SquadControl.KEY);
        int room = SquadView.get().room(player);
        Optional<HubView.Invite> invitation = control.invitation(player)
                .map(i -> new HubView.Invite(Component.literal(name(server, i.from())), (i.ticksLeft() + 19) / 20));
        Orders orders = Squads.orders(player);
        List<HubView.Mate> mates = new ArrayList<>();
        for (UUID companion : companions.companionsOf(player.getUUID())) mates.add(mate(player, companion, orders));
        return new HubView(squads, room == Integer.MAX_VALUE ? -1 : Math.max(0, room), player.getUUID().equals(leader), squad, invitation,
                squads ? candidates(player, control) : List.of(), orders.engagement(), mates);
    }

    /** Without a squad to show: his scoreboard team as the lib's view has it (online), him first. */
    private static List<UUID> teamOf(ServerPlayer player) {
        List<UUID> out = new ArrayList<>();
        out.add(player.getUUID());
        SquadView.get().onlineSquad(player).stream().filter(p -> p != player)
                .sorted(Comparator.comparing(p -> p.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER))
                .forEach(p -> out.add(p.getUUID()));
        return out;
    }

    /** Online players in no squad, other than him, by name: whom he may ask in. */
    private static List<HubView.Candidate> candidates(ServerPlayer player, SquadControl control) {
        List<HubView.Candidate> out = new ArrayList<>();
        for (ServerPlayer p : player.server.getPlayerList().getPlayers()) {
            if (p != player && control.members(p.getUUID()).isEmpty()) out.add(new HubView.Candidate(p.getUUID(), p.getGameProfile().getName()));
        }
        out.sort(Comparator.comparing(HubView.Candidate::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static HubView.Member playerRow(MinecraftServer server, UUID id, boolean leader) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        Optional<HubView.Spot> spot = p == null ? Optional.empty()
                : Optional.of(new HubView.Spot(p.level().dimension().location(), p.blockPosition(), true));
        return new HubView.Member(id, true, Component.literal(name(server, id)), Optional.empty(), leader, false, true, state(p), health(p), spot,
                Optional.empty(), Optional.empty());
    }

    private static HubView.Member companionRow(MinecraftServer server, UUID companion, UUID owner, boolean his, boolean onDuty) {
        CompanionEntity her = Whereabouts.find(server, companion);
        Hires.Hire hire = Hires.of(server).of(companion).orElse(null);
        Orders orders = Squads.orders(owner);
        boolean parked = Hires.of(server).parked(companion);
        return new HubView.Member(companion, false, name(her, hire), Optional.of(Component.literal(name(server, owner))), false, his, onDuty,
                state(her, hire, Hires.of(server)), health(her), parked ? Optional.empty() : spot(her, hire), Optional.of(orders.standing(companion).kind()), Optional.of(orders.engagement()));
    }

    private static HubView.Mate mate(ServerPlayer player, UUID companion, Orders orders) {
        CompanionEntity her = Whereabouts.find(player.server, companion);
        Hires.Hire hire = Hires.of(player.server).of(companion).orElse(null);
        boolean parked = Hires.of(player.server).parked(companion);
        boolean here = her != null && her.level() == player.level();
        ItemStack held = her != null ? her.getMainHandItem().copy() : ItemStack.EMPTY;
        String specialty = her != null ? her.persona().specialty().getSerializedName() : hire != null ? Who.specialty(hire.who()).orElse("") : "";
        Plight plight = hire == null ? Plight.FINE : hire.plight();
        var plan = Hires.of(player.server).care(companion);
        boolean resting = plight == Plight.RESTING && hire.aboard() && plan != null && (parked || her != null && her.bed() != null);
        long fee = plight == Plight.INFIRMARY || resting ? Rescues.fee(player) : -1;
        var visit = resting ? new HubView.Visit(plan.episode, plan.stage(), plan.left(), !parked, plan.attending(),
                here && dev.apoc.companion.rescue.Ward.near(player, her), her != null && dev.apoc.companion.rescue.Ward.unstable(her))
                : HubView.Visit.NONE;
        return new HubView.Mate(companion, dev.apoc.companion.reserve.Service.ranked(name(her, hire), Hires.of(player.server).contract(companion)), hire != null ? hire.who() : "", specialty, hire == null || hire.onDuty(), state(her, hire, Hires.of(player.server)), health(her),
                here ? her.getId() : -1, held, Arms.gunClass(held), her != null ? Arms.loaded(her) : -1, her != null ? Arms.carried(her) : -1,
                her != null ? Arms.medicine(her) : -1, parked ? Optional.empty() : spot(her, hire), her != null ? her.outfit() : Outfit.FIELD, her != null && Duty.canAct(her),
                her != null && inReach(player, her), orders.standing(companion).kind(), fee,
                fee >= 0 && (fee == 0 || Wallet.get().balance(player.getUUID()) >= fee), hire == null ? 0 : Rescues.restLeft(hire),
                hire != null && plight == Plight.FINE && Rescues.inDanger(player.server, hire, her) ? (int) (SquadConfig.restMillis() / 60_000) : -1, visit);
    }

    /** Whether {@code player} may have {@code her} equipment screen now: hers, near, up, keeping no shop. */
    public static boolean inReach(ServerPlayer player, CompanionEntity her) {
        return player.getUUID().equals(her.getOwnerUUID()) && dev.apoc.companion.CompanionMenu.accessible(player, her);
    }

    /** How a companion is: past her body first (waiting to be rescued, in the infirmary, resting, loaded or not), then as her body is. */
    private static HubView.State state(@Nullable CompanionEntity her, @Nullable Hires.Hire hire, Hires hires) {
        if (hire != null) {
            switch (hire.plight()) {
                case AWAITING -> {
                    return HubView.State.AWAITING;
                }
                case INFIRMARY -> {
                    return HubView.State.INFIRMARY;
                }
                case RESTING -> {
                    return HubView.State.RESTING;
                }
                case FINE -> {
                    if (hires.parked(hire.companion())) return hire.onDuty() ? HubView.State.RETURNING : HubView.State.STORED;
                    if (her == null && hires.canRecallBackup(hire.companion())) return HubView.State.DISTANT;
                }
            }
        }
        return state(her);
    }

    private static HubView.State state(@Nullable LivingEntity e) {
        if (e == null) return HubView.State.AWAY;
        if (!e.isAlive()) return HubView.State.DEAD;
        MedicalApi medical = MedicalApi.get();
        if (medical.isOut(e)) return HubView.State.OUT;
        return medical.isDowned(e) ? HubView.State.DOWNED : HubView.State.FINE;
    }

    private static float health(@Nullable LivingEntity e) {
        return e == null || !e.isAlive() || e.getMaxHealth() <= 0 ? -1 : Math.min(1, e.getHealth() / e.getMaxHealth());
    }

    /** Where she is: now, if she is loaded; else where she was last seen; else not known. */
    private static Optional<HubView.Spot> spot(@Nullable CompanionEntity her, @Nullable Hires.Hire hire) {
        if (her != null) return Optional.of(new HubView.Spot(her.level().dimension().location(), her.blockPosition(), true));
        return hire == null ? Optional.empty() : hire.seen().map(at -> new HubView.Spot(at.dimension().location(), at.pos(), false));
    }

    /** Her name: as she is called, if she is loaded (plain: the screen needs no hover text); else who the hires say she is. */
    private static Component name(@Nullable CompanionEntity her, @Nullable Hires.Hire hire) {
        if (her != null) return her.getName();
        return hire != null ? Who.name(hire) : Component.translatable("apoc_companion.squad.companion");
    }

    /** The name {@code player} goes by: online, or as the server last knew them; their UUID for one it never knew. */
    static String name(MinecraftServer server, UUID player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        return server.getProfileCache() == null ? player.toString()
                : server.getProfileCache().get(player).map(p -> p.getName()).orElse(player.toString());
    }
}
