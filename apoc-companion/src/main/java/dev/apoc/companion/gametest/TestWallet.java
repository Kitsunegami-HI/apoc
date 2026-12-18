package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-trade's wallet, as far as taking her on asks it, for her GameTests (which run without it): balances set by the
 * tests ({@link #BALANCES}), and what was taken, for what ({@link #TAKEN}). Only without apoc-trade; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestWallet implements Wallet {
    static final Map<UUID, Long> BALANCES = new ConcurrentHashMap<>();
    record Taken(UUID player, long amount, ResourceLocation reason) {}
    static final List<Taken> TAKEN = new CopyOnWriteArrayList<>();

    private TestWallet() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_trade")) ApocServices.provide(Wallet.KEY, new TestWallet(), ApocCompanion.MODID);
    }

    @Override
    public long balance(UUID player) {
        return BALANCES.getOrDefault(player, 0L);
    }

    @Override
    public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
        long has = balance(player);
        if (amount < 0 || has < amount) return false;
        BALANCES.put(player, has - amount);
        TAKEN.add(new Taken(player, amount, reason));
        return true;
    }

    @Override
    public boolean deposit(UUID player, long amount, ResourceLocation reason) {
        if (amount < 0) return false;
        BALANCES.merge(player, amount, Long::sum);
        return true;
    }
}
