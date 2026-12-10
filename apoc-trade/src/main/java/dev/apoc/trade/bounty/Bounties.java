package dev.apoc.trade.bounty;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * Pays {@link Bounty bounties}: twice for a player's first of each kind. On a sortie they wait until the player extracts,
 * and are lost if they do not; otherwise they are paid at once. What waits, and what kinds each player has killed, is in
 * {@code data/apoc_trade_bounties.dat} beside the overworld.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Bounties extends SavedData {
    private static final String NAME = "apoc_trade_bounties";
    private static final Factory<Bounties> FACTORY = new Factory<>(Bounties::new, Bounties::load, null);
    public static final ResourceLocation REASON = ApocTrade.id("bounty");

    private static final class Log {
        /** The kinds killed for a bounty. */
        final Set<ResourceLocation> killed = new HashSet<>();
        boolean sortie;
        /** What the sortie has earned so far. */
        long waiting;
    }

    private final Map<UUID, Log> logs = new HashMap<>();

    public static Bounties get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code player}'s, about to be changed. */
    private static Log change(ServerPlayer player) {
        Bounties data = get(player.server);
        data.setDirty();
        return data.logs.computeIfAbsent(player.getUUID(), p -> new Log());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onKill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        EntityType<?> type = event.getEntity().getType();
        long money = Bounty.on(type);
        if (money == 0) return;
        Log log = change(player);
        boolean first = log.killed.add(EntityType.getKey(type));
        if (first) money *= 2;
        MutableComponent text = Component.translatable(first ? "apoc_trade.bounty.first" : "apoc_trade.bounty.got", Mailbox.money(money));
        if (log.sortie) {
            log.waiting += money;
            text.append(Component.translatable("apoc_trade.bounty.waiting"));
        } else {
            pay(player, money);
        }
        player.displayClientMessage(text, true);
    }

    private static void pay(ServerPlayer player, long money) {
        if (TradeWallet.change(player.server, player.getUUID(), money, REASON)) Milestones.grant(player, TradeMilestones.BOUNTY);
    }

    @SubscribeEvent
    static void onStart(SortieEvent.Start event) {
        Log log = change(event.player());
        log.sortie = true;
        log.waiting = 0;
    }

    @SubscribeEvent
    static void onFail(SortieEvent.Fail event) {
        Log log = change(event.player());
        log.sortie = false;
        log.waiting = 0;
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        Log log = change(event.player());
        long money = log.waiting;
        log.sortie = false;
        log.waiting = 0;
        if (money == 0) return;
        pay(event.player(), money);
        event.player().sendSystemMessage(Component.translatable("apoc_trade.bounty.paid", Mailbox.money(money)));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        logs.forEach((player, log) -> {
            CompoundTag t = new CompoundTag();
            CompoundTag killed = new CompoundTag();
            log.killed.forEach(id -> killed.putBoolean(id.toString(), true));
            t.put("killed", killed);
            t.putBoolean("sortie", log.sortie);
            t.putLong("waiting", log.waiting);
            tag.put(player.toString(), t);
        });
        return tag;
    }

    public static Bounties load(CompoundTag tag, HolderLookup.Provider registries) {
        Bounties data = new Bounties();
        for (String player : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(player);
            try {
                Log log = new Log();
                for (String id : t.getCompound("killed").getAllKeys()) log.killed.add(ResourceLocation.parse(id));
                log.sortie = t.getBoolean("sortie");
                log.waiting = t.getLong("waiting");
                data.logs.put(UUID.fromString(player), log);
            } catch (IllegalArgumentException | ResourceLocationException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
