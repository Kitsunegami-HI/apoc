package dev.apoc.trade.research;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.shelf.ShelfTrade;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What each player has unlocked, the pieces and research notes they have towards more, and what is being researched for
 * them ({@code data/apoc_trade_unlocks.dat} beside the overworld). A player has an {@link Unlock} under its id; an id the
 * data packs have no unlock for counts just the same.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Unlocks extends SavedData {
    private static final String NAME = "apoc_trade_unlocks";
    private static final Factory<Unlocks> FACTORY = new Factory<>(Unlocks::new, Unlocks::load, null);
    /** The action posted as a {@link PlayerActionEvent} before a research is begun. */
    public static final ResourceLocation ACTION = ApocTrade.id("research");

    private static final class Log {
        final Set<ResourceLocation> unlocked = new HashSet<>();
        final Map<ResourceLocation, Integer> pieces = new HashMap<>();
        /** What is being researched, and when ({@link TradeClock#millis()}) it is done. */
        final Map<ResourceLocation, Long> running = new HashMap<>();
        int notes;
    }

    private final Map<UUID, Log> logs = new HashMap<>();

    public static Unlocks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    private Log log(ServerPlayer player) {
        return logs.computeIfAbsent(player.getUUID(), p -> new Log());
    }

    /** {@code player}'s, about to be changed. */
    private static Log change(ServerPlayer player) {
        Unlocks data = get(player.server);
        data.setDirty();
        return data.log(player);
    }

    public static boolean has(ServerPlayer player, ResourceLocation id) {
        return get(player.server).log(player).unlocked.contains(id);
    }

    public static Set<ResourceLocation> unlocked(ServerPlayer player) {
        return Set.copyOf(get(player.server).log(player).unlocked);
    }

    /** How many pieces of {@code id} the player has, of one they have not got. */
    public static int pieces(ServerPlayer player, ResourceLocation id) {
        return get(player.server).log(player).pieces.getOrDefault(id, 0);
    }

    /** {@code player} has {@code id} from now on. */
    public static void give(ServerPlayer player, ResourceLocation id) {
        Log log = change(player);
        if (!log.unlocked.add(id)) return;
        log.pieces.remove(id);
        log.running.remove(id);
        player.sendSystemMessage(Component.translatable("apoc_trade.unlock.got", Unlock.title(id)));
        Unlock.LOADER.get(id).ifPresent(u -> {
            player.awardRecipesByKey(u.recipes());
            u.reward().ifPresent(r -> r.grant(player));
        });
    }

    /** {@code n} more pieces of {@code id}, which may make it whole. */
    public static void givePieces(ServerPlayer player, ResourceLocation id, int n) {
        Log log = change(player);
        if (log.unlocked.contains(id)) return;
        int whole = Unlock.LOADER.get(id).map(Unlock::pieces).orElse(1);
        int have = log.pieces.merge(id, n, (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
        if (have >= whole) give(player, id);
        else player.sendSystemMessage(Component.translatable("apoc_trade.unlock.pieces", Unlock.title(id), have, whole));
    }

    /** {@code player} has not got {@code id} any more, nor pieces of it, nor is it being researched. */
    public static boolean take(ServerPlayer player, ResourceLocation id) {
        Log log = change(player);
        return log.unlocked.remove(id) | log.pieces.remove(id) != null | log.running.remove(id) != null;
    }

    public static int notes(ServerPlayer player) {
        return get(player.server).log(player).notes;
    }

    public static void setNotes(ServerPlayer player, int notes) {
        change(player).notes = notes;
    }

    /** When {@code id}, being researched for {@code player}, is done; empty if it is not. */
    public static Optional<Long> doneAt(ServerPlayer player, ResourceLocation id) {
        return Optional.ofNullable(get(player.server).log(player).running.get(id));
    }

    /** Whether {@code faction} is researching something for {@code player}: it does one thing at a time for each. */
    public static boolean busy(ServerPlayer player, ResourceLocation faction) {
        return get(player.server).log(player).running.keySet().stream()
                .anyMatch(id -> Unlock.LOADER.get(id).flatMap(Unlock::research).filter(r -> r.faction().equals(faction)).isPresent());
    }

    /** Has {@code faction} begin to research {@code id} for {@code player}, for its price; why not, if not. */
    public static Optional<Component> research(ServerPlayer player, ResourceLocation faction, ResourceLocation id) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return Optional.of(Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused")));
        Unlock.Research r = Unlock.LOADER.get(id).flatMap(Unlock::research).filter(x -> x.faction().equals(faction)).orElse(null);
        if (r == null || has(player, id)) return Optional.of(Component.translatable("apoc_trade.research.gone"));
        if (!r.openTo(player)) return Optional.of(r.lockedReason().orElse(Component.translatable("apoc_trade.research.gone")));
        if (busy(player, faction)) return Optional.of(Component.translatable("apoc_trade.research.busy"));
        switch (ShelfTrade.pay(player, r.price(), "research " + id)) {
            case BOUGHT -> {
                change(player).running.put(id, TradeClock.millis() + r.minutes() * 60_000L);
                return Optional.empty();
            }
            case UNAVAILABLE -> {
                return Optional.of(Component.translatable("apoc_trade.shelf.outcome.unavailable"));
            }
            case CANT_AFFORD -> {
                return Optional.of(Component.translatable("apoc_trade.shelf.outcome.cant_afford"));
            }
            default -> {
                return Optional.of(Component.translatable("apoc_trade.shelf.outcome.failed"));
            }
        }
    }

    /** Gives {@code player} what was researched for them and is done; what the data packs lost waits until they have it again. */
    public static void finish(ServerPlayer player) {
        long now = TradeClock.millis();
        List<ResourceLocation> done = get(player.server).log(player).running.entrySet().stream()
                .filter(e -> e.getValue() <= now).map(Map.Entry::getKey).filter(id -> Unlock.LOADER.get(id).isPresent()).sorted().toList();
        done.forEach(id -> give(player, id));
    }

    /** Also right after a player comes back: what was done while they were away. */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 == 0) event.getServer().getPlayerList().getPlayers().forEach(Unlocks::finish);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        logs.forEach((player, log) -> {
            CompoundTag t = new CompoundTag();
            CompoundTag unlocked = new CompoundTag();
            log.unlocked.forEach(id -> unlocked.putBoolean(id.toString(), true));
            t.put("unlocked", unlocked);
            CompoundTag pieces = new CompoundTag();
            log.pieces.forEach((id, n) -> pieces.putInt(id.toString(), n));
            t.put("pieces", pieces);
            CompoundTag running = new CompoundTag();
            log.running.forEach((id, at) -> running.putLong(id.toString(), at));
            t.put("running", running);
            t.putInt("notes", log.notes);
            tag.put(player.toString(), t);
        });
        return tag;
    }

    public static Unlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        Unlocks data = new Unlocks();
        for (String player : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(player);
            try {
                Log log = new Log();
                for (String id : t.getCompound("unlocked").getAllKeys()) log.unlocked.add(ResourceLocation.parse(id));
                CompoundTag pieces = t.getCompound("pieces");
                for (String id : pieces.getAllKeys()) log.pieces.put(ResourceLocation.parse(id), pieces.getInt(id));
                CompoundTag running = t.getCompound("running");
                for (String id : running.getAllKeys()) log.running.put(ResourceLocation.parse(id), running.getLong(id));
                log.notes = t.getInt("notes");
                data.logs.put(UUID.fromString(player), log);
            } catch (IllegalArgumentException | ResourceLocationException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
