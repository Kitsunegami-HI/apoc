package dev.apoc.raid.squad;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.CompanionQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The squads players form to sortie together (design doc: apoc-raid owns squads; decided item 21 asks for them). A player
 * invites another, who accepts; the squad lasts across sorties until its members leave, and a squad left with one
 * member is gone. Kept with the world by UUID, so it holds while members are offline. Invitations are not kept: they
 * lapse after a minute or a restart, or when turned down. The cap counts companions too: each on duty takes a place in her
 * owner's squad.
 */
public final class Squads extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_squads";
    /** Ticks an invitation stays open. */
    public static final int INVITE_TICKS = 60 * 20;

    /** A squad: its first member leads, and the next one takes over when the leader leaves. */
    public record Squad(UUID id, List<UUID> members) {
        static final Codec<Squad> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Squad::id),
                UUIDUtil.CODEC.listOf().fieldOf("members").forGetter(Squad::members)
        ).apply(i, Squad::new));

        public Squad {
            members = List.copyOf(members);
        }

        public UUID leader() {
            return members.getFirst();
        }

        public boolean has(UUID player) {
            return members.contains(player);
        }
    }

    /** An invitation: who asked, and the game time it lapses at. */
    public record Invite(UUID inviter, long expiresAt) {}

    /** What a squad command came to: a translation key under {@code commands.apoc_raid.squad.}, and whether it worked. */
    public record Outcome(boolean ok, String key) {
        static Outcome ok(String key) {
            return new Outcome(true, key);
        }

        public static Outcome no(String key) {
            return new Outcome(false, key);
        }
    }

    private final Map<UUID, Squad> squads = new LinkedHashMap<>();
    private final Map<UUID, UUID> squadOf = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    /** Players out on a sortie, online or not (decided item 27: their squad takes no one in meanwhile). */
    private final Set<UUID> out = new HashSet<>();

    private Squads() {}

    public static Squads of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Squads::new, Squads::load, null), ID);
    }

    private static Squads load(CompoundTag tag, HolderLookup.Provider registries) {
        Squads data = new Squads();
        Squad.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("squads"))
                .resultOrPartial(e -> LOG.error("Some squads could not be read: {}", e))
                .ifPresent(list -> list.forEach(data::put));
        UUIDUtil.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("out")).result().ifPresent(data.out::addAll);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Squad.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(squads.values())).ifSuccess(t -> tag.put("squads", t));
        UUIDUtil.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(out)).ifSuccess(t -> tag.put("out", t));
        return tag;
    }

    private void put(Squad squad) {
        Squad old = squads.put(squad.id(), squad);
        if (old != null) old.members().forEach(squadOf::remove);
        squad.members().forEach(m -> squadOf.put(m, squad.id()));
        setDirty();
    }

    private void drop(Squad squad) {
        squads.remove(squad.id());
        squad.members().forEach(squadOf::remove);
        setDirty();
    }

    /** Marks {@code player} as out on a sortie, or back. */
    public void setOut(UUID player, boolean isOut) {
        if (isOut ? out.add(player) : out.remove(player)) setDirty();
    }

    /** Whether {@code player}, or anyone in their squad, online or not, is out on a sortie. */
    public boolean squadOut(UUID player) {
        if (out.contains(player)) return true;
        Squad squad = squadOf(player).orElse(null);
        return squad != null && squad.members().stream().anyMatch(out::contains);
    }

    public Optional<Squad> squadOf(UUID player) {
        UUID id = squadOf.get(player);
        return id == null ? Optional.empty() : Optional.ofNullable(squads.get(id));
    }

    /** Whether the two are in one squad; false when either is in none. */
    public boolean sameSquad(UUID a, UUID b) {
        UUID squad = squadOf.get(a);
        return squad != null && squad.equals(squadOf.get(b));
    }

    /**
     * How many places {@code player}'s squad takes up: its players and the companions on duty with them (lib 1.24.0
     * {@code CompanionQuery}, on duty 1.25.0; design doc: a companion takes a place in the squad, one off duty none),
     * online or not. A player in no squad is a squad of one, with his companions.
     */
    public int places(UUID player) {
        return places(squadOf(player).map(Squad::members).orElse(List.of(player)));
    }

    /** The places {@code players} take up, with their companions on duty. */
    static int places(List<UUID> players) {
        int places = 0;
        for (UUID p : players) places += 1 + CompanionQuery.get().onDutyOf(p).size();
        return places;
    }

    /**
     * {@code inviter} asks {@code invitee} into their squad (one is founded when the invitation is taken up, if the
     * inviter has none). The invitee joins by {@link #accept}ing within {@link #INVITE_TICKS}; a newer invitation
     * replaces an older one. Refused when the squad has no room for the invitee and their companions.
     */
    public Outcome invite(UUID inviter, UUID invitee, long now, int maxSize) {
        if (inviter.equals(invitee)) return Outcome.no("invite.self");
        Squad squad = squadOf(inviter).orElse(null);
        if (squad != null && squad.has(invitee)) return Outcome.no("invite.already");
        if (places(inviter) + places(List.of(invitee)) > maxSize) return Outcome.no("full");
        invites.put(invitee, new Invite(inviter, now + INVITE_TICKS));
        return Outcome.ok("invite.sent");
    }

    /** Who invited {@code player}, if they hold an invitation still open. */
    public Optional<UUID> inviterOf(UUID player, long now) {
        return invitation(player, now).map(Invite::inviter);
    }

    /** The invitation {@code player} holds, if it is still open. */
    public Optional<Invite> invitation(UUID player, long now) {
        Invite invite = invites.get(player);
        return invite == null || invite.expiresAt() < now ? Optional.empty() : Optional.of(invite);
    }

    /** {@code player} turns down the invitation he holds: it is gone. Who had asked, if it was still open. */
    public Optional<UUID> decline(UUID player, long now) {
        Invite invite = invites.remove(player);
        return invite == null || invite.expiresAt() < now ? Optional.empty() : Optional.of(invite.inviter());
    }

    /** {@code player} takes up the invitation they hold, leaving any squad they were in. */
    public Outcome accept(UUID player, long now, int maxSize) {
        Invite invite = invites.remove(player);
        if (invite == null || invite.expiresAt() < now) return Outcome.no("accept.none");
        Squad squad = squadOf(invite.inviter()).orElse(null);
        if (squad != null && squad.has(player)) return Outcome.no("invite.already");
        if (places(invite.inviter()) + places(List.of(player)) > maxSize) return Outcome.no("full");
        leave(player);
        squad = squadOf(invite.inviter()).orElseGet(() -> new Squad(UUID.randomUUID(), List.of(invite.inviter())));
        List<UUID> members = new ArrayList<>(squad.members());
        members.add(player);
        put(new Squad(squad.id(), members));
        return Outcome.ok("accept.joined");
    }

    /** {@code player} leaves their squad; the next member leads, and one left alone has no squad any more. */
    public Outcome leave(UUID player) {
        Squad squad = squadOf(player).orElse(null);
        if (squad == null) return Outcome.no("none");
        List<UUID> members = new ArrayList<>(squad.members());
        members.remove(player);
        squadOf.remove(player);
        if (members.size() < 2) drop(squad);
        else put(new Squad(squad.id(), members));
        return Outcome.ok("left");
    }

    /** The leader puts {@code target} out of the squad. */
    public Outcome kick(UUID leader, UUID target) {
        Squad squad = squadOf(leader).orElse(null);
        if (squad == null) return Outcome.no("none");
        if (!squad.leader().equals(leader)) return Outcome.no("kick.not_leader");
        if (leader.equals(target) || !squad.has(target)) return Outcome.no("kick.not_member");
        leave(target);
        return Outcome.ok("kick.done");
    }
}
