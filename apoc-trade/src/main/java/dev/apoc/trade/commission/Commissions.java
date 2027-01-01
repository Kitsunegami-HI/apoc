package dev.apoc.trade.commission;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.SquadView;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * Which {@link Commission}s each player has taken on, how far they are and where they were sent, which they have done, and
 * what they drew from each {@link Pool} ({@code data/apoc_trade_commissions.dat} beside the overworld).
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Commissions extends SavedData {
    private static final String NAME = "apoc_trade_commissions";
    private static final Factory<Commissions> FACTORY = new Factory<>(Commissions::new, Commissions::load, null);
    /** The action posted as a {@link PlayerActionEvent} before a commission is taken on, handed in or given up. */
    public static final ResourceLocation ACTION = ApocTrade.id("commission");

    /** One taken on. */
    private static final class Taken {
        /** How much of each goal is done. */
        int[] done;
        /** The building it is for, if it is for one. */
        @Nullable
        final Site site;
        /** This one time of taking it on, which what is fetched for it bears. */
        final UUID errand;

        Taken(int[] done, @Nullable Site site, UUID errand) {
            this.done = done;
            this.site = site;
            this.errand = errand;
        }
    }

    /** What was drawn from a pool. */
    private static final class Draw {
        /** Which draw ({@link Pool.Every#now}). */
        final String when;
        final List<ResourceLocation> drawn;
        /** Those of them done since. */
        final Set<ResourceLocation> done = new HashSet<>();

        Draw(String when, List<ResourceLocation> drawn) {
            this.when = when;
            this.drawn = drawn;
        }
    }

    /** Whose draw it is: the pool's, or for one each faction draws from itself, that faction's. */
    private record Desk(ResourceLocation pool, Optional<ResourceLocation> faction) {
        String key() {
            return faction.map(f -> pool + " " + f).orElse(pool.toString());
        }

        static Desk parse(String key) {
            String[] parts = key.split(" ", 2);
            return new Desk(ResourceLocation.parse(parts[0]), parts.length < 2 ? Optional.empty() : Optional.of(ResourceLocation.parse(parts[1])));
        }
    }

    private static final class Log {
        final Map<ResourceLocation, Taken> taken = new LinkedHashMap<>();
        final Set<ResourceLocation> done = new HashSet<>();
        final Map<Desk, Draw> draws = new HashMap<>();
    }

    private final Map<UUID, Log> logs = new HashMap<>();

    public static Commissions get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code player}'s, less the draws that are over and what goes with them: each call may be the first of a new day. */
    private static Log log(ServerPlayer player) {
        Commissions all = get(player.server);
        Log log = all.logs.computeIfAbsent(player.getUUID(), p -> new Log());
        boolean over = log.draws.entrySet().removeIf(e -> {
            Pool pool = Pool.LOADER.get(e.getKey().pool).orElse(null);
            // A pool that did not load, for a mistake in its file, is not over.
            if (pool == null || pool.every().now(player.server).equals(e.getValue().when)) return false;
            if (pool.expires()) e.getValue().drawn.forEach(log.taken::remove);
            return true;
        });
        if (over) all.setDirty();
        return log;
    }

    // --- what there is

    /**
     * Whether {@code faction} has commissions of its own in the data packs: only its merchants take commissions on and
     * hand out those any merchant does. A faction with none (千两's, whose trust stands for her favour) keeps no desk for them.
     */
    public static boolean hasOwn(ResourceLocation faction) {
        return Commission.LOADER.entries().values().stream().anyMatch(c -> c.faction().equals(faction) && !c.anywhere());
    }

    /** What {@code player} has drawn from {@code pool} at {@code faction}'s merchants, done or not; a new draw if it is time. */
    public static List<ResourceLocation> drawn(ServerPlayer player, ResourceLocation pool, ResourceLocation faction) {
        Pool from = Pool.LOADER.get(pool).orElse(null);
        return from == null ? List.of() : List.copyOf(draw(player, pool, from, faction).drawn);
    }

    /** The draw there is, filled up if there were too few open to {@code player} to fill it before; or a new one. */
    private static Draw draw(ServerPlayer player, ResourceLocation id, Pool pool, ResourceLocation faction) {
        Log log = log(player);
        Desk desk = new Desk(id, pool.anywhere() ? Optional.empty() : Optional.of(faction));
        Draw draw = log.draws.get(desk);
        if (draw != null && draw.drawn.size() >= pool.slots()) return draw;
        if (draw == null) {
            log.draws.put(desk, draw = new Draw(pool.every().now(player.server), new ArrayList<>()));
            get(player.server).setDirty();
        }
        List<ResourceLocation> drawn = draw.drawn;
        Map<ResourceLocation, Commission> open = new TreeMap<>();
        Commission.LOADER.entries().forEach((c, commission) -> {
            if (commission.offer().pool().filter(id::equals).isEmpty() || !pool.anywhere() && !commission.faction().equals(faction)) return;
            if (drawn.contains(c) || log.taken.containsKey(c) || !commission.offer().repeat() && log.done.contains(c) || !open(player, commission)) return;
            open.put(c, commission);
        });
        // The same if it were drawn again: nobody gets another by some accident of when it is.
        RandomSource random = RandomSource.create(RandomSupport.mixStafford13(player.getUUID().hashCode() * 31L + (desk.key() + draw.when).hashCode()) + drawn.size());
        while (drawn.size() < pool.slots() && !open.isEmpty()) {
            int roll = random.nextInt(open.values().stream().mapToInt(c -> c.offer().weight()).sum());
            for (Map.Entry<ResourceLocation, Commission> e : open.entrySet()) {
                roll -= e.getValue().offer().weight();
                if (roll >= 0) continue;
                drawn.add(e.getKey());
                break;
            }
            open.remove(drawn.getLast());
            get(player.server).setDirty();
        }
        return draw;
    }

    /** Whether {@code player} meets all it requires, and there is one of its place to go to. */
    private static boolean open(ServerPlayer player, Commission c) {
        return c.requires().stream().allMatch(r -> r.test(player)) && (c.place().isEmpty() || site(player.server, c).isPresent());
    }

    /** The building {@code c} would be for, taken on now. */
    private static Optional<Site> site(MinecraftServer server, Commission c) {
        return c.where().flatMap(place -> Places.find(server, place));
    }

    /** What a merchant of {@code faction} has for {@code player}: a promotion first, those of pools last. */
    public static List<ResourceLocation> offered(ServerPlayer player, ResourceLocation faction) {
        Log log = log(player);
        int due = Trust.due(player, faction);
        Map<ResourceLocation, Commission> offered = new HashMap<>();
        Commission.LOADER.entries().forEach((id, c) -> {
            boolean anywhere = c.anywhere();
            if (!anywhere && !c.faction().equals(faction)) return;
            if (log.taken.containsKey(id)) {
                offered.put(id, c);
                return;
            }
            if (c.promotes() != 0 && c.promotes() != due) return;
            if (c.offer().pool().isEmpty()) {
                if (!log.done.contains(id) && open(player, c)) offered.put(id, c);
                return;
            }
            Pool pool = Pool.LOADER.get(c.offer().pool().get()).orElse(null);
            if (pool == null) return;
            Draw draw = draw(player, c.offer().pool().get(), pool, faction);
            // Its building may have gone since it was drawn.
            if (draw.drawn.contains(id) && !draw.done.contains(id) && open(player, c)) offered.put(id, c);
        });
        return offered.keySet().stream().sorted(Comparator.<ResourceLocation>comparingInt(
                id -> offered.get(id).promotes() > 0 ? 0 : offered.get(id).offer().pool().isEmpty() ? 1 : offered.get(id).anywhere() ? 3 : 2)
                .thenComparing(Comparator.naturalOrder())).toList();
    }

    // --- how far they are

    public static boolean accepted(ServerPlayer player, ResourceLocation id) {
        return log(player).taken.containsKey(id);
    }

    /** Whether {@code player} has ever done it. */
    public static boolean done(ServerPlayer player, ResourceLocation id) {
        return log(player).done.contains(id);
    }

    /** Those {@code player} has taken on, the oldest first. */
    public static Map<ResourceLocation, Commission> taken(ServerPlayer player) {
        Map<ResourceLocation, Commission> out = new LinkedHashMap<>();
        for (ResourceLocation id : log(player).taken.keySet()) Commission.LOADER.get(id).ifPresent(c -> out.put(id, c));
        return out;
    }

    /** The building {@code player} was sent to for {@code id}, if they have taken it on and it is for one. */
    public static Optional<Site> site(ServerPlayer player, ResourceLocation id) {
        return Optional.ofNullable(log(player).taken.get(id)).map(t -> t.site);
    }

    /** How much of goal {@code goal} is done, without what they could hand in now. */
    private static int counted(Taken taken, int goal) {
        // Data changed under it: a goal added since is not begun.
        return goal < taken.done.length ? taken.done[goal] : 0;
    }

    /** How much of goal {@code goal} is done, counting what the player could hand in here and now. */
    public static int progress(ServerPlayer player, ResourceLocation id, Commission c, int goal) {
        Taken taken = log(player).taken.get(id);
        Goal g = c.goals().get(goal);
        int done = taken == null ? 0 : counted(taken, goal);
        if (taken == null && !(g instanceof Goal.Deliver) && !(g instanceof Goal.Gun)) return 0;
        if (g instanceof Goal.Advance a) return done > 0 || has(player, a) ? 1 : 0;
        if (done < g.count()) done += handed(player, taken, g, goal).map(which -> Carried.count(player, which)).orElse(0);
        return Math.min(done, g.count());
    }

    /** Whether {@code player} has the advancement, and all else that is asked with it. */
    private static boolean has(ServerPlayer player, Goal.Advance goal) {
        return goal.done(player) && goal.common().holds(player, player);
    }

    /**
     * What {@code player} can hand in to a merchant now for goal {@code goal}, if it is one of handing in. The conditions of
     * a thing fetched were asked as it was taken.
     */
    private static Optional<Predicate<ItemStack>> handed(ServerPlayer player, @Nullable Taken taken, Goal g, int goal) {
        if (!(g instanceof Goal.Fetch) && !g.common().holds(player, player)) return Optional.empty();
        return switch (g) {
            case Goal.Deliver d when d.byHand() -> Optional.of(d.ingredient());
            case Goal.Gun gun -> Optional.of(gun.gun()::test);
            case Goal.Fetch fetch when taken != null -> Optional.of(stack -> CommissionItem.is(stack, taken.errand, goal));
            default -> Optional.empty();
        };
    }

    /** Whether goal {@code goal} is to be done now: always, but in one that goes in order, only after those before it. */
    public static boolean reached(ServerPlayer player, ResourceLocation id, Commission c, int goal) {
        return !c.inOrder() || IntStream.range(0, goal).allMatch(i -> given(player, id, c, i));
    }

    /** Whether goal {@code goal} is settled: not only on them, to be handed in. */
    public static boolean given(ServerPlayer player, ResourceLocation id, Commission c, int goal) {
        Taken taken = log(player).taken.get(id);
        return taken != null && (counted(taken, goal) >= c.goals().get(goal).count() || c.goals().get(goal) instanceof Goal.Advance a && has(player, a));
    }

    /** Whose merchants take {@code c}. */
    public static Component takenBy(Commission c) {
        return c.anywhere() ? Component.translatable("apoc_trade.commission.anyone") : Trust.name(c.faction());
    }

    /** Why it cannot be finished yet, if it cannot. */
    public static Optional<Component> wanting(ServerPlayer player, ResourceLocation id, Commission c) {
        for (int i = 0; i < c.goals().size(); i++) {
            Goal g = c.goals().get(i);
            int left = g.count() - progress(player, id, c, i);
            if (left <= 0) continue;
            return Optional.of(switch (g) {
                case Goal.Deliver d when !d.byHand() -> Component.translatable("apoc_trade.commission.wanting.extract", left);
                case Goal.Deliver d -> Component.translatable("apoc_trade.commission.wanting.more", left);
                case Goal.Kill k -> Component.translatable("apoc_trade.commission.wanting.more", left);
                default -> Component.translatable("apoc_trade.commission.wanting.undone");
            });
        }
        return Optional.empty();
    }

    /** Whether {@code player} has anything on them that it asks for, all or a part. */
    public static boolean canHandIn(ServerPlayer player, ResourceLocation id, Commission c) {
        Taken taken = log(player).taken.get(id);
        if (taken == null) return false;
        return IntStream.range(0, c.goals().size()).anyMatch(i -> reached(player, id, c, i) && progress(player, id, c, i) > counted(taken, i)
                && handed(player, taken, c.goals().get(i), i).isPresent());
    }

    /** Whether {@code player} may rise to trust level {@code level}: no commission promotes to it, or they did one that does. */
    public static boolean promoted(ServerPlayer player, ResourceLocation faction, int level) {
        boolean any = false;
        for (Map.Entry<ResourceLocation, Commission> e : Commission.LOADER.entries().entrySet()) {
            if (e.getValue().promotes() != level || !e.getValue().faction().equals(faction)) continue;
            // Not log(): this is asked of a player's trust, of which a draw asks in turn.
            Log log = get(player.server).logs.get(player.getUUID());
            if (log != null && log.done.contains(e.getKey())) return true;
            any = true;
        }
        return !any;
    }

    // --- at the merchant's

    public record Result(boolean success, Component text) {}

    private static Optional<Component> refused(ServerPlayer player) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        return check.isCanceled() ? Optional.of(Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused"))) : Optional.empty();
    }

    /**
     * Takes on {@code id}, or if {@code player} has, hands in what they have on them for it, and with all of it done
     * finishes it, at a merchant of {@code faction}.
     */
    public static Result act(ServerPlayer player, ResourceLocation faction, ResourceLocation id) {
        Optional<Component> refused = refused(player);
        if (refused.isPresent()) return new Result(false, refused.get());
        Commission c = Commission.LOADER.get(id).orElse(null);
        if (c == null || !offered(player, faction).contains(id)) return new Result(false, Component.translatable("apoc_trade.commission.gone"));
        Taken taken = log(player).taken.get(id);
        if (taken == null) return take(player, id, c);

        int handed = 0;
        for (int i = 0; i < c.goals().size(); i++) {
            Goal g = c.goals().get(i);
            int left = g.count() - counted(taken, i);
            Predicate<ItemStack> which = handed(player, taken, g, i).orElse(null);
            if (which == null || left <= 0 || !reached(player, id, c, i)) continue;
            int some = Carried.take(player, which, left);
            add(taken, c, i, some);
            handed += some;
        }
        if (handed > 0) get(player.server).setDirty();
        Optional<Component> wanting = wanting(player, id, c);
        if (wanting.isPresent()) {
            return handed == 0 ? new Result(false, wanting.get()) : new Result(true, Component.translatable("apoc_trade.commission.part", handed, wanting.get()));
        }
        return finish(player, id, c);
    }

    /** Takes {@code c} on for {@code player}, whatever it requires, for the nearest building of its place. */
    public static Result take(ServerPlayer player, ResourceLocation id, Commission c) {
        Optional<Site> site = site(player.server, c);
        if (c.place().isPresent() && site.isEmpty()) return new Result(false, Component.translatable("apoc_trade.commission.nowhere"));
        log(player).taken.put(id, new Taken(new int[c.goals().size()], site.orElse(null), UUID.randomUUID()));
        get(player.server).setDirty();
        return new Result(true, Component.translatable("apoc_trade.commission.accepted", c.title()));
    }

    private static Result finish(ServerPlayer player, ResourceLocation id, Commission c) {
        Log log = log(player);
        int before = Trust.level(player, c.faction());
        log.taken.remove(id);
        log.done.add(id);
        log.draws.values().forEach(d -> {
            if (d.drawn.contains(id)) d.done.add(id);
        });
        get(player.server).setDirty();
        Trust.get(player.server).add(player.getUUID(), c.faction(), c.trust());
        c.reward().ifPresent(r -> r.grant(player));
        Milestones.grant(player, TradeMilestones.COMMISSION);
        return new Result(true, Trust.risen(player, c.faction(), before, Component.translatable("apoc_trade.commission.done", c.title())));
    }

    /** {@code player} gives {@code id} up: how far they were is forgotten, and it can be taken on again while it is offered. */
    public static Result giveUp(ServerPlayer player, ResourceLocation id) {
        Optional<Component> refused = refused(player);
        if (refused.isPresent()) return new Result(false, refused.get());
        if (log(player).taken.remove(id) == null) return new Result(false, Component.translatable("apoc_trade.commission.gone"));
        get(player.server).setDirty();
        return new Result(true, Component.translatable("apoc_trade.commission.given_up", Commission.LOADER.get(id).map(Commission::title).orElse(Component.literal(id.toString()))));
    }

    // --- in the field

    private static void add(Taken taken, Commission c, int goal, int more) {
        if (taken.done.length < c.goals().size()) taken.done = Arrays.copyOf(taken.done, c.goals().size());
        taken.done[goal] = Math.min(taken.done[goal] + more, c.goals().get(goal).count());
    }

    /** {@code more} of goal {@code goal} of {@code id} is done; tells the player. */
    static void credit(ServerPlayer player, ResourceLocation id, Commission c, int goal, int more) {
        Taken taken = log(player).taken.get(id);
        if (taken == null) return;
        add(taken, c, goal, more);
        get(player.server).setDirty();
        Goal g = c.goals().get(goal);
        boolean all = wanting(player, id, c).isEmpty(), step = counted(taken, goal) >= g.count();
        Component text = all ? Component.translatable("apoc_trade.commission.ready", c.title(), takenBy(c))
                : step ? Component.translatable("apoc_trade.commission.step", c.title(), g.describe(player, c.where()))
                : Component.translatable("apoc_trade.commission.progress", c.title(), counted(taken, goal), g.count());
        player.displayClientMessage(text, !all && !step);
    }

    /** Marks all of {@code id}, which {@code player} has taken on, as done: for operators trying out a commission. */
    public static void complete(ServerPlayer player, ResourceLocation id, Commission c) {
        for (int i = 0; i < c.goals().size(); i++) credit(player, id, c, i, c.goals().get(i).count());
    }

    /** Forgets all {@code player} has taken on, done and drawn. */
    public static void reset(ServerPlayer player) {
        get(player.server).logs.remove(player.getUUID());
        get(player.server).setDirty();
    }

    /** A goal {@code player} is to do now. */
    record Open(ResourceLocation id, Commission commission, int index, Goal goal, @Nullable Site site, UUID errand) {
        /** Whether {@code pos} is where its {@code at} says; anywhere, if it says nothing. */
        boolean at(Level level, BlockPos pos) {
            String at = goal.common().at().orElse(null);
            if (at == null) return true;
            if (site == null || !site.contains(level, pos)) return false;
            return at.equals(Place.INSIDE) || spot().filter(box -> box.isInside(pos)).isPresent();
        }

        private Optional<BoundingBox> spot() {
            return commission.where().flatMap(place -> Optional.ofNullable(place.spots().get(goal.common().at().orElseThrow())).map(s -> site.box(place, s)));
        }
    }

    /** The goals {@code player} is to do now, of all they have taken on, as a copy. */
    static List<Open> open(ServerPlayer player) {
        Log log = get(player.server).logs.get(player.getUUID());
        if (log == null || log.taken.isEmpty()) return List.of();
        List<Open> out = new ArrayList<>();
        log(player).taken.forEach((id, taken) -> Commission.LOADER.get(id).ifPresent(c -> {
            for (int i = 0; i < c.goals().size(); i++) {
                Goal g = c.goals().get(i);
                if (counted(taken, i) < g.count() && reached(player, id, c, i)) out.add(new Open(id, c, i, g, taken.site, taken.errand));
            }
        }));
        return out;
    }

    /** A kill counts for everyone in the squad of whoever made it, a companion's for her owner's squad. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onKill(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        // What the fire they set or the fall they caused finishes is theirs too, as the game itself reckons it.
        LivingEntity killer = event.getSource().getEntity() instanceof LivingEntity by ? by : victim.getKillCredit();
        if (killer == null || victim.getServer() == null) return;
        boolean head = GunMods.headshot(victim);
        for (ServerPlayer player : victim.getServer().getPlayerList().getPlayers()) {
            List<Open> open = open(player);
            if (open.stream().noneMatch(o -> o.goal instanceof Goal.Kill) || !SquadView.get().sameSquad(player, killer)) continue;
            for (Open o : open) {
                if (o.goal instanceof Goal.Kill kill && kill.counts(victim, killer, head) && kill.common().holds(player, killer)
                        && o.at(victim.level(), victim.blockPosition())) credit(player, o.id, o.commission, o.index, 1);
            }
        }
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        ServerPlayer player = event.player();
        // One goal after another: what one lets come next is taken with it.
        taken(player).forEach((id, c) -> {
            for (int i = 0; i < c.goals().size(); i++) {
                if (!(c.goals().get(i) instanceof Goal.Deliver d) || !d.extracted() || !reached(player, id, c, i) || !d.common().holds(player, player)) continue;
                Taken taken = log(player).taken.get(id);
                int some = taken == null ? 0 : Carried.take(player, d.ingredient(), d.count() - counted(taken, i));
                if (some > 0) credit(player, id, c, i, some);
            }
        });
    }

    /** {@code player} is back from a sortie with one of those taken on for it, or with her body, and she had done her share of it. */
    public static void broughtHome(ServerPlayer player, boolean alive) {
        for (Open o : open(player)) {
            if (o.goal instanceof Goal.BringHome home && home.who().is(alive) && home.common().holds(player, player)) credit(player, o.id, o.commission, o.index, 1);
        }
    }

    // --- kept

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        logs.forEach((player, log) -> {
            CompoundTag t = new CompoundTag();
            CompoundTag taken = new CompoundTag();
            log.taken.forEach((id, one) -> {
                CompoundTag o = new CompoundTag();
                o.putIntArray("done", one.done);
                o.putUUID("errand", one.errand);
                if (one.site != null) Site.CODEC.encodeStart(NbtOps.INSTANCE, one.site).result().ifPresent(site -> o.put("site", site));
                taken.put(id.toString(), o);
            });
            t.put("taken", taken);
            t.put("done", ids(log.done));
            CompoundTag draws = new CompoundTag();
            log.draws.forEach((desk, draw) -> {
                CompoundTag d = new CompoundTag();
                d.putString("when", draw.when);
                d.put("drawn", ids(draw.drawn));
                d.put("done", ids(draw.done));
                draws.put(desk.key(), d);
            });
            t.put("draws", draws);
            tag.put(player.toString(), t);
        });
        return tag;
    }

    private static ListTag ids(Collection<ResourceLocation> ids) {
        ListTag list = new ListTag();
        ids.forEach(id -> list.add(StringTag.valueOf(id.toString())));
        return list;
    }

    private static List<ResourceLocation> ids(CompoundTag tag, String name) {
        List<ResourceLocation> out = new ArrayList<>();
        for (Tag t : tag.getList(name, Tag.TAG_STRING)) out.add(ResourceLocation.parse(t.getAsString()));
        return out;
    }

    public static Commissions load(CompoundTag tag, HolderLookup.Provider registries) {
        Commissions data = new Commissions();
        for (String player : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(player);
            try {
                Log log = new Log();
                CompoundTag taken = t.getCompound("taken");
                for (String id : taken.getAllKeys()) {
                    CompoundTag one = taken.getCompound(id);
                    Site site = one.contains("site") ? Site.CODEC.parse(NbtOps.INSTANCE, one.get("site")).result().orElse(null) : null;
                    log.taken.put(ResourceLocation.parse(id), new Taken(one.getIntArray("done"), site, one.getUUID("errand")));
                }
                log.done.addAll(ids(t, "done"));
                CompoundTag draws = t.getCompound("draws");
                for (String desk : draws.getAllKeys()) {
                    CompoundTag d = draws.getCompound(desk);
                    Draw draw = new Draw(d.getString("when"), ids(d, "drawn"));
                    draw.done.addAll(ids(d, "done"));
                    log.draws.put(Desk.parse(desk), draw);
                }
                data.logs.put(UUID.fromString(player), log);
            } catch (IllegalArgumentException | ResourceLocationException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
