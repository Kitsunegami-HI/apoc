package dev.apoc.trade.commission;

import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ResourceLocationException;
import net.minecraft.Util;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * Which {@link Commission}s each player has taken on, how far they are, and which they have done
 * ({@code data/apoc_trade_commissions.dat} beside the overworld). Orders are for the day: at the server's midnight those
 * taken on and those done are forgotten, and three others are up.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Commissions extends SavedData {
    private static final String NAME = "apoc_trade_commissions";
    private static final Factory<Commissions> FACTORY = new Factory<>(Commissions::new, Commissions::load, null);
    /** The action posted as a {@link PlayerActionEvent} before a commission is taken on or handed in. */
    public static final ResourceLocation ACTION = ApocTrade.id("commission");
    /** How many orders a player gets a day. */
    public static final int DAILY = 3;

    private static final class Log {
        /** The day the orders in here are of. */
        long day;
        /** Taken on, and how much of each is done. */
        final Map<ResourceLocation, Integer> active = new HashMap<>();
        final Set<ResourceLocation> done = new HashSet<>();
    }

    private final Map<UUID, Log> logs = new HashMap<>();

    public static Commissions get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code player}'s, less yesterday's orders: each call may be the first of a new day, and find one gone. */
    private Log log(UUID player) {
        Log log = logs.computeIfAbsent(player, p -> new Log());
        long today = TradeClock.day();
        if (log.day != today) {
            log.day = today;
            log.active.keySet().removeIf(Commissions::isOrder);
            log.done.removeIf(Commissions::isOrder);
            setDirty();
        }
        return log;
    }

    private static Log log(ServerPlayer player) {
        return get(player.server).log(player.getUUID());
    }

    private static boolean isOrder(ResourceLocation id) {
        return Commission.LOADER.get(id).map(Commission::daily).orElse(false);
    }

    /** Today's orders for {@code player}: the same all day, others tomorrow. */
    public static List<ResourceLocation> orders(UUID player) {
        List<ResourceLocation> all = new ArrayList<>();
        Commission.LOADER.entries().forEach((id, c) -> {
            if (c.daily()) all.add(id);
        });
        all.sort(Comparator.naturalOrder());
        Util.shuffle(all, RandomSource.create(RandomSupport.mixStafford13(player.hashCode() * 31L + TradeClock.day())));
        return all.subList(0, Math.min(DAILY, all.size()));
    }

    /**
     * Whether {@code faction} has commissions of its own in the data packs: only its merchants take commissions on and
     * hand out the day's orders. A faction with none (千两's, whose trust stands for her favour) keeps no desk for them.
     */
    public static boolean hasOwn(ResourceLocation faction) {
        return Commission.LOADER.entries().values().stream().anyMatch(c -> !c.daily() && c.faction().equals(faction));
    }

    /** What a merchant of {@code faction} has for {@code player}: a promotion first, orders last. */
    public static List<ResourceLocation> offered(ServerPlayer player, ResourceLocation faction) {
        Log log = log(player);
        List<ResourceLocation> orders = orders(player.getUUID());
        int due = Trust.due(player, faction);
        Map<ResourceLocation, Commission> offered = new HashMap<>();
        Commission.LOADER.entries().forEach((id, c) -> {
            if (log.done.contains(id) || !c.daily() && !c.faction().equals(faction)) return;
            boolean open = c.daily() ? orders.contains(id) : c.promotes() == 0 || c.promotes() == due;
            if (open || log.active.containsKey(id)) offered.put(id, c);
        });
        return offered.keySet().stream().sorted(Comparator.<ResourceLocation>comparingInt(
                id -> offered.get(id).daily() ? 2 : offered.get(id).promotes() > 0 ? 0 : 1).thenComparing(Comparator.naturalOrder())).toList();
    }

    public static boolean accepted(ServerPlayer player, ResourceLocation id) {
        return log(player).active.containsKey(id);
    }

    /** How much of it is done, counting what the player could hand in here and now. */
    public static int progress(ServerPlayer player, ResourceLocation id, Commission c) {
        int done = log(player).active.getOrDefault(id, 0);
        if (c.task() instanceof Commission.Deliver d && d.byHand()) done += count(player, d.ingredient());
        if (c.task() instanceof Commission.Advance a && a.done(player)) done = 1;
        return Math.min(done, c.task().goal());
    }

    /** Why it cannot be handed in yet, if it cannot. */
    public static Optional<Component> wanting(ServerPlayer player, ResourceLocation id, Commission c) {
        int left = c.task().goal() - progress(player, id, c);
        if (left <= 0) return Optional.empty();
        if (c.task() instanceof Commission.Advance) return Optional.of(Component.translatable("apoc_trade.commission.wanting.advancement"));
        boolean extract = c.task() instanceof Commission.Deliver d && !d.byHand();
        return Optional.of(Component.translatable(extract ? "apoc_trade.commission.wanting.extract" : "apoc_trade.commission.wanting.more", left));
    }

    /** Whether {@code player} may rise to trust level {@code level}: no commission promotes to it, or they did one that does. */
    public static boolean promoted(ServerPlayer player, ResourceLocation faction, int level) {
        boolean any = false;
        for (Map.Entry<ResourceLocation, Commission> e : Commission.LOADER.entries().entrySet()) {
            if (e.getValue().promotes() != level || !e.getValue().faction().equals(faction)) continue;
            if (log(player).done.contains(e.getKey())) return true;
            any = true;
        }
        return !any;
    }

    public record Result(boolean success, Component text) {}

    /** Takes on {@code id}, or hands it in if {@code player} has, at a merchant of {@code faction}. */
    public static Result act(ServerPlayer player, ResourceLocation faction, ResourceLocation id) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Result(false, Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused")));
        Commission c = Commission.LOADER.get(id).orElse(null);
        if (c == null || !offered(player, faction).contains(id)) return new Result(false, Component.translatable("apoc_trade.commission.gone"));
        Log log = log(player);
        if (!log.active.containsKey(id)) {
            log.active.put(id, 0);
            get(player.server).setDirty();
            return new Result(true, Component.translatable("apoc_trade.commission.accepted", c.title()));
        }
        Optional<Component> wanting = wanting(player, id, c);
        if (wanting.isPresent()) return new Result(false, wanting.get());
        if (c.task() instanceof Commission.Deliver d && d.byHand()) take(player, d.ingredient(), d.count() - log.active.getOrDefault(id, 0));
        int before = Trust.level(player, c.faction());
        log.active.remove(id);
        log.done.add(id);
        get(player.server).setDirty();
        Trust.get(player.server).add(player.getUUID(), c.faction(), c.trust());
        c.reward().ifPresent(r -> r.grant(player));
        Milestones.grant(player, TradeMilestones.COMMISSION);
        return new Result(true, Trust.risen(player, c.faction(), before, Component.translatable("apoc_trade.commission.done", c.title())));
    }

    private static int count(ServerPlayer player, Ingredient ingredient) {
        int n = 0;
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack s : list) if (ingredient.test(s)) n += s.getCount();
        }
        return n;
    }

    private static void take(ServerPlayer player, Ingredient ingredient, int count) {
        if (count > 0) new Costs.Items(ingredient, count).pay(player);
    }

    /** {@code more} of {@code id} is done; tells the player. */
    private static void credit(ServerPlayer player, ResourceLocation id, Commission c, int more) {
        Log log = log(player);
        int done = Math.min(log.active.getOrDefault(id, 0) + more, c.task().goal());
        log.active.put(id, done);
        get(player.server).setDirty();
        boolean all = done == c.task().goal();
        player.displayClientMessage(all ? Component.translatable("apoc_trade.commission.ready", c.title())
                : Component.translatable("apoc_trade.commission.progress", c.title(), done, c.task().goal()), !all);
    }

    /** What {@code player} has taken on and not finished, as a copy. */
    private static Map<ResourceLocation, Commission> unfinished(ServerPlayer player) {
        Map<ResourceLocation, Commission> out = new HashMap<>();
        log(player).active.forEach((id, done) -> Commission.LOADER.get(id).filter(c -> done < c.task().goal()).ifPresent(c -> out.put(id, c)));
        return out;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onKill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        unfinished(player).forEach((id, c) -> {
            if (c.task() instanceof Commission.Kill kill && kill.counts(event.getEntity().getType())) credit(player, id, c, 1);
        });
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        ServerPlayer player = event.player();
        unfinished(player).forEach((id, c) -> {
            if (!(c.task() instanceof Commission.Deliver d) || !d.extracted()) return;
            int some = Math.min(count(player, d.ingredient()), d.count() - log(player).active.getOrDefault(id, 0));
            if (some == 0) return;
            take(player, d.ingredient(), some);
            credit(player, id, c, some);
        });
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        logs.forEach((player, log) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("day", log.day);
            CompoundTag active = new CompoundTag();
            log.active.forEach((id, n) -> active.putInt(id.toString(), n));
            t.put("active", active);
            CompoundTag done = new CompoundTag();
            log.done.forEach(id -> done.putBoolean(id.toString(), true));
            t.put("done", done);
            tag.put(player.toString(), t);
        });
        return tag;
    }

    public static Commissions load(CompoundTag tag, HolderLookup.Provider registries) {
        Commissions data = new Commissions();
        for (String player : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(player);
            try {
                Log log = new Log();
                log.day = t.getLong("day");
                CompoundTag active = t.getCompound("active");
                for (String id : active.getAllKeys()) log.active.put(ResourceLocation.parse(id), active.getInt(id));
                for (String id : t.getCompound("done").getAllKeys()) log.done.add(ResourceLocation.parse(id));
                data.logs.put(UUID.fromString(player), log);
            } catch (IllegalArgumentException | ResourceLocationException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
