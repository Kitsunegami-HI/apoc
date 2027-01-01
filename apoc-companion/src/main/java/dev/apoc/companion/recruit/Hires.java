package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.reserve.Contract;
import dev.apoc.companion.bond.Bond;
import net.minecraft.server.level.ServerPlayer;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Memento;
import dev.apoc.companion.bond.Disposition;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.CarePlan;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * Who has taken on which companion, kept with the world ({@code data/apoc_companion_hires.dat}, beside the overworld's):
 * by UUID, so it holds while she is in an unloaded chunk or her owner is offline. It is how a companion is counted in her
 * owner's squad ({@code CompanionQuery}), and how a player has one 千两 at most (the lead, 2026-12-19: the stall
 * brings one for whoever has none). A companion's own data says who owns her too; this is the world's list of them. She leaves it when she dies for
 * good (permanent death, a server switch, or {@code /kill}): waiting to be rescued, in the infirmary and resting she is
 * still hired ({@link Plight}).
 *
 * <p>Each also keeps whether she is on duty (her owner's switch on the integrated screen; on when taken on), and where
 * she was last seen ({@code hub.Whereabouts}), so the screen can say where she is when she is not loaded.
 */
public final class Hires extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_companion_hires";
    /** Who 千两 is, in the list. */
    public static final String SENRYOU = "senryou";

    /**
     * One taken on: the companion, who owns her, who she is ({@link #SENRYOU}), whether she is on duty (her owner's
     * switch), and where she was last seen (the dimension and block; none before she has been). Then how she is past her
     * body ({@link Plight}: well, 待救, in the infirmary for her fee, resting), the region epoch where she fell (the map's
     * refresh is when it moves on), when her rest is over (real time, epoch milliseconds), whether she has been brought
     * aboard for it, her things left behind; and her watch by her owner's corpse, if he died while she lived (design doc:
     * companions, 倒下、待救和复活). Waiting to be rescued, where she lies ({@code lies}): the place whose region's epoch
     * {@code epoch} is (where she fell, or where she was last carried to; not {@code seen}, which follows her as she is
     * carried).
     */
    public record Hire(UUID companion, UUID owner, String who, boolean onDuty, Optional<GlobalPos> seen, Plight plight, long epoch, long restUntil,
                       boolean aboard, Optional<Watch> waiting, Optional<GlobalPos> lies) {
        static final Codec<Hire> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("companion").forGetter(Hire::companion),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Hire::owner),
                Codec.STRING.fieldOf("who").forGetter(Hire::who),
                Codec.BOOL.optionalFieldOf("on_duty", true).forGetter(Hire::onDuty),
                GlobalPos.CODEC.optionalFieldOf("seen").forGetter(Hire::seen),
                Plight.CODEC.optionalFieldOf("plight", Plight.FINE).forGetter(Hire::plight),
                Codec.LONG.optionalFieldOf("epoch", 0L).forGetter(Hire::epoch),
                Codec.LONG.optionalFieldOf("rest_until", 0L).forGetter(Hire::restUntil),
                Codec.BOOL.optionalFieldOf("aboard", false).forGetter(Hire::aboard),
                Watch.CODEC.optionalFieldOf("waiting").forGetter(Hire::waiting),
                GlobalPos.CODEC.optionalFieldOf("lies").forGetter(Hire::lies)
        ).apply(i, Hire::new));

        Hire(UUID companion, UUID owner, String who, boolean onDuty, Optional<GlobalPos> seen) {
            this(companion, owner, who, onDuty, seen, Plight.FINE, 0, 0, false, Optional.empty(), Optional.empty());
        }

        Hire onDuty(boolean on) {
            return new Hire(companion, owner, who, on, seen, plight, epoch, restUntil, aboard, waiting, lies);
        }

        Hire seen(GlobalPos at) {
            return new Hire(companion, owner, who, onDuty, Optional.of(at), plight, epoch, restUntil, aboard, waiting, lies);
        }

        Hire plight(Plight to, long epoch, long restUntil, boolean aboard) {
            return new Hire(companion, owner, who, onDuty, seen, to, epoch, restUntil, aboard, waiting, lies);
        }

        Hire waiting(Optional<Watch> by) {
            return new Hire(companion, owner, who, onDuty, seen, plight, epoch, restUntil, aboard, by, lies);
        }

        Hire lies(Optional<GlobalPos> at, long epoch) {
            return new Hire(companion, owner, who, onDuty, seen, plight, epoch, restUntil, aboard, waiting, at);
        }

        /** In her squad's ranks: on duty by her owner's switch, and well (not waiting to be rescued, in the infirmary, resting). */
        public boolean active() {
            return onDuty && plight == Plight.FINE;
        }
    }

    /** Her watch by her owner's corpse at {@code by}, until the region's epoch where she is moves on from {@code epoch}. */
    public record Watch(GlobalPos by, long epoch) {
        static final Codec<Watch> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("by").forGetter(Watch::by),
                Codec.LONG.fieldOf("epoch").forGetter(Watch::epoch)
        ).apply(i, Watch::new));
    }

    private final Map<UUID, Hire> hires = new LinkedHashMap<>();

    private final Map<UUID, Set<UUID>> byOwner = new LinkedHashMap<>();

    private void index(Hire hire) {
        byOwner.computeIfAbsent(hire.owner(), ignored -> new LinkedHashSet<>()).add(hire.companion());
    }

    private void unindex(Hire hire) {
        Set<UUID> ids = byOwner.get(hire.owner());
        ids.remove(hire.companion());
        if (ids.isEmpty()) byOwner.remove(hire.owner());
    }

    // A chunk backup becomes authoritative only when parked. The generation lets us
    // reject the older chunk copy even after a successful summon in a different dimension.
    private record Body(CompoundTag tag, boolean parked) {}

    private final Map<UUID, CarePlan> care = new LinkedHashMap<>();
    public CarePlan care(UUID id) { return care.get(id); }

    public void admit(UUID id, boolean abandoned) {
        var plan = CarePlan.begin(abandoned);
        setWaiting(id, Optional.empty());
        setOnDuty(id, false);
        setPlight(id, Plight.RESTING, 0, System.currentTimeMillis() + plan.duration, false);
        care.put(id, plan);
    }

    private final Map<UUID, Long> presented = new LinkedHashMap<>(), snacks = new LinkedHashMap<>();
    private final Map<UUID, Bond> bonds = new LinkedHashMap<>();
    private final Map<UUID, Body> bodies = new LinkedHashMap<>();
    private final Map<UUID, Long> generations = new LinkedHashMap<>();
    private final Map<UUID, Contract> contracts = new LinkedHashMap<>();

    /** What {@code companion}, of the reserve, was taken on as; null for anyone else. */
    public @Nullable Contract contract(UUID companion) {
        return contracts.get(companion);
    }

    public void sign(UUID companion, Contract contract) {
        contracts.put(companion, contract);
        setDirty();
    }

    // Session-only work. Locate only a legacy body missing from the roster at login.
    final Set<UUID> reconcile = new HashSet<>();
    final Set<UUID> locate = new HashSet<>();

    private Hires() {}

    public static Hires of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Hires::new, Hires::load, null), ID);
    }

    /**
     * Writes the hires now, if anything changed, not at the next autosave. Someone is in the roster and no longer in the
     * world: her chunk goes to the disk without her in seconds, and a server killed before the autosave would lose her.
     */
    public static void write(MinecraftServer server) {
        if (of(server).isDirty()) server.overworld().getDataStorage().save();
    }

    /** The hires saved in {@code tag}, as the world reads them back (also for GameTests). */
    public static Hires read(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag, registries);
    }

    private static Hires load(CompoundTag tag, HolderLookup.Provider registries) {
        Hires data = new Hires();
        Hire.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("hires"))
                .resultOrPartial(e -> LOG.error("Some hired companions could not be read: {}", e))
                .ifPresent(list -> list.forEach(h -> data.hires.put(h.companion(), h)));
        data.hires.values().forEach(data::index);
        CompoundTag saved = tag.getCompound("roster");
        for (UUID id : data.hires.keySet()) {
            CompoundTag entry = saved.getCompound(id.toString());
            Hire hire = data.hires.get(id);
            if (hire.plight() == Plight.RESTING) {
                data.care.put(id, entry.contains("care", net.minecraft.nbt.Tag.TAG_COMPOUND)
                        ? CarePlan.load(entry.getCompound("care")) : CarePlan.begin(false));
                if (!tag.getBoolean("optional_recovery")) data.setOnDuty(id, false);
            } else if (hire.plight() == Plight.INFIRMARY && !tag.getBoolean("optional_recovery")) {
                // Old fee gates have no start time. Do not impose a new wait on migration.
                data.setOnDuty(id, false);
                data.setPlight(id, Plight.RESTING, 0, 0, hire.aboard());
                data.care.put(id, CarePlan.begin(false));
            }
            if (entry.contains("bond", net.minecraft.nbt.Tag.TAG_COMPOUND)) data.bonds.put(id, Bond.load(entry.getCompound("bond")));
            if (entry.contains("presented", 4)) data.presented.put(id, entry.getLong("presented"));
            if (entry.contains("contract", net.minecraft.nbt.Tag.TAG_COMPOUND)) Contract.load(entry.getCompound("contract")).ifPresent(c -> data.contracts.put(id, c));
            if (entry.contains("snack", 4)) data.snacks.put(id, entry.getLong("snack"));
            if (entry.contains("generation")) data.generations.put(id, entry.getLong("generation"));
            if (entry.contains("body", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                data.bodies.put(id, new Body(entry.getCompound("body").copy(), entry.getBoolean("parked")));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Hire.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(hires.values())).ifSuccess(t -> tag.put("hires", t));
        CompoundTag saved = new CompoundTag();
        for (UUID id : hires.keySet()) {
            CompoundTag entry = new CompoundTag();
            if (care.containsKey(id)) entry.put("care", care.get(id).save());
            if (bonds.containsKey(id)) entry.put("bond", bonds.get(id).save());
            if (presented.containsKey(id)) entry.putLong("presented", presented.get(id));
            if (contracts.containsKey(id)) entry.put("contract", contracts.get(id).save());
            if (snacks.containsKey(id)) entry.putLong("snack", snacks.get(id));
            if (generations.containsKey(id)) entry.putLong("generation", generation(id));
            Body body = bodies.get(id);
            if (body != null) {
                entry.put("body", body.tag().copy());
                entry.putBoolean("parked", body.parked());
            }
            if (!entry.isEmpty()) saved.put(id.toString(), entry);
        }
        tag.putBoolean("optional_recovery", true);
        tag.put("roster", saved);
        return tag;
    }

    /** {@code companion}, who is {@code who}, is {@code owner}'s from now on, on duty and well. */
    public void note(UUID companion, UUID owner, String who) {
        Hire was = hires.get(companion);
        if (was != null && (!was.owner().equals(owner) || !was.who().equals(who))) {
            bonds.remove(companion);
            presented.remove(companion);
            snacks.remove(companion);
        }
        if (was != null) unindex(was);
        care.remove(companion);
        Hire hire = new Hire(companion, owner, who, true, was != null ? was.seen() : Optional.empty());
        hires.put(companion, hire);
        index(hire);
        setDirty();
    }

    /** {@code companion} goes on duty, or off; nothing for one nobody has taken on. */
    public void setOnDuty(UUID companion, boolean on) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.onDuty() == on) return;
        hires.put(companion, hire.onDuty(on));
        setDirty();
    }

    /**
     * Whether {@code companion} is on duty: her owner's switch on, and well (lib 1.25.0 {@code CompanionQuery#onDuty}: one
     * waiting to be rescued, in the infirmary or resting takes no place and goes nowhere with him). True for one nobody
     * has taken on.
     */
    public boolean onDuty(UUID companion) {
        Hire hire = hires.get(companion);
        return hire == null || hire.active() && !parked(companion);
    }

    /** How {@code companion} is past her body; well for one nobody has taken on. */
    public Plight plight(UUID companion) {
        Hire hire = hires.get(companion);
        return hire == null ? Plight.FINE : hire.plight();
    }

    /**
     * {@code companion} is in {@code plight} from now on: the region epoch that counts for it, when her rest is over (epoch
     * milliseconds), and whether she is aboard for it. Nothing for one nobody has taken on.
     */
    public void setPlight(UUID companion, Plight plight, long epoch, long restUntil, boolean aboard) {
        Hire hire = hires.get(companion);
        if (hire == null) return;
        if (plight != Plight.RESTING) care.remove(companion);
        hires.put(companion, hire.plight(plight, epoch, restUntil, aboard));
        if (plight == Plight.FINE && hire.plight() != Plight.FINE) reconcile.add(companion);
        setDirty();
    }

    /**
     * {@code companion}, waiting to be rescued, lies at {@code at} from now on (fallen there, or carried there), and the map's
     * refresh that counts for her is that of its region: {@code epoch}. Nothing for one nobody has taken on.
     */
    public void setLies(UUID companion, GlobalPos at, long epoch) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.lies().filter(at::equals).isPresent() && hire.epoch() == epoch) return;
        hires.put(companion, hire.lies(Optional.of(at), epoch));
        setDirty();
    }

    /** {@code companion} keeps watch by her owner's corpse from now on; empty: no more. */
    public void setWaiting(UUID companion, Optional<Watch> watch) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.waiting().equals(watch)) return;
        hires.put(companion, hire.waiting(watch));
        setDirty();
    }

    /** {@code companion} is at {@code at} now; nothing for one nobody has taken on. */
    public void seen(UUID companion, GlobalPos at) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.seen().filter(at::equals).isPresent()) return;
        hires.put(companion, hire.seen(at));
        setDirty();
    }

    /** {@code companion} is nobody's any more. */
    public void forget(UUID companion) {
        bonds.remove(companion);
        contracts.remove(companion);
        care.remove(companion);
        presented.remove(companion);
        snacks.remove(companion);
        bodies.remove(companion);
        generations.remove(companion);
        reconcile.remove(companion);
        locate.remove(companion);
        Hire old = hires.remove(companion);
        if (old != null) {
            unindex(old);
            setDirty();
        }
    }

    public long presentedAt(UUID owner, UUID id) {
        Hire hire = hires.get(id);
        return hire != null && hire.owner().equals(owner) ? presented.getOrDefault(id, -1L) : -1L;
    }

    public Reply gift(ServerPlayer p, CompanionEntity her) {
        if (her.reserve()) return Reply.NONE;
        var id = her.getUUID();
        var hire = hires.get(id);
        if (hire == null || !hire.owner().equals(p.getUUID()) || !p.getUUID().equals(her.getOwnerUUID())
                || !hire.who().equals(Recruiting.who(her)) || her.isRemoved() || Roster.leftover(her))
            return Reply.NONE;
        long now = p.level().getGameTime();
        return Memento.choose(Memento.of(her), bond(p.getUUID(), id),
                now, presented.containsKey(id), Memento.wantsSnack(p),
                now - snacks.getOrDefault(id, -24000L) >= 24000);
    }

    /** Commit only at the handoff. A full inventory (including creative) must never destroy a gift. */
    public boolean deliver(ServerPlayer p, CompanionEntity her,
                           Reply kind) {
        if (her.reserve() || !Memento.handing(her) || kind != gift(p, her)
                || Together.reply(her.reaction()) != kind) return false;
        var id = her.getUUID();
        var profile = Memento.of(her);
        boolean token = kind == Reply.TOKEN;
        var stack = token ? Memento.signed(profile, p, her, profile.occasion(bond(p.getUUID(), id)))
                : profile.display(false);
        var pack = p.getInventory();
        if (pack.getFreeSlot() < 0 && pack.getSlotWithRemainingSpace(stack) < 0) return false;
        if (!pack.add(stack) || !stack.isEmpty()) return false;
        (token ? presented : snacks).put(id, p.level().getGameTime());
        setDirty();
        return true;
    }

    /** Only this hire's owner can read her history. A body snapshot never rolls back a memory. */
    public Bond bond(UUID owner, UUID id) {
        Hire hire = hires.get(id);
        return hire != null && hire.owner().equals(owner) ? bonds.getOrDefault(id, Bond.NEW) : Bond.NEW;
    }

    public boolean remember(CompanionEntity her, UUID owner, Bond.Event event, Disposition.Response response) {
        if (her.reserve()) return false;
        UUID id = her.getUUID();
        Hire hire = hires.get(id);
        if (hire == null || !hire.owner().equals(owner) || !owner.equals(her.getOwnerUUID())
                || !hire.who().equals(Recruiting.who(her)) || her.isRemoved() || Roster.leftover(her)) return false;
        Bond before = bonds.getOrDefault(id, Bond.NEW);
        Bond after = before.remember(event, response, her.level().getGameTime(), her.level().dimension().location(), her.blockPosition());
        if (after == before) return false;
        bonds.put(id, after);
        setDirty();
        return true;
    }

    public boolean parked(UUID id) {
        Body body = bodies.get(id);
        return body != null && body.parked();
    }

    long generation(UUID id) {
        return generations.getOrDefault(id, 0L);
    }

    void remember(UUID id, CompoundTag tag, boolean park) {
        bodies.put(id, new Body(tag, park));
        setDirty();
    }

    public boolean canRecallBackup(UUID id) {
        Body body = bodies.get(id);
        return body != null && !body.parked() && body.tag().getBoolean("apoc_can_recall");
    }

    public boolean parkBackup(UUID id) {
        Body body = bodies.get(id);
        if (body == null) return false;
        if (!body.parked()) remember(id, body.tag(), true);
        return true;
    }

    /** Out of the roster for now, her body kept: {@link #arrived} drops it, {@link #parkBackup} puts her back. */
    void leaving(UUID id) {
        Body body = bodies.get(id);
        if (body != null && body.parked()) remember(id, body.tag(), false);
    }

    Optional<CompoundTag> snapshot(UUID id) {
        return Optional.ofNullable(bodies.get(id)).map(body -> body.tag().copy());
    }

    void arrived(UUID id, long generation) {
        generations.put(id, generation);
        bodies.remove(id);
        setDirty();
    }

    void clearBackup(UUID id) {
        if (!parked(id) && bodies.remove(id) != null) setDirty();
    }

    public Optional<Hire> of(UUID companion) {
        return Optional.ofNullable(hires.get(companion));
    }

    /** The companions {@code owner} has taken on. */
    public List<UUID> companionsOf(UUID owner) {
        return List.copyOf(byOwner.getOrDefault(owner, Set.of()));
    }

    /**
     * Whether {@code owner} has taken on one who is {@code who} ({@link #SENRYOU}): a player has one 千两 at most (the lead,
     * 2026-12-19), counted while she is well, waiting to be rescued, in the infirmary or resting.
     */
    public boolean has(UUID owner, String who) {
        for (UUID id : byOwner.getOrDefault(owner, Set.of())) if (hires.get(id).who().equals(who)) return true;
        return false;
    }

    /** Everyone taken on. */
    public List<Hire> all() {
        return List.copyOf(hires.values());
    }
}
