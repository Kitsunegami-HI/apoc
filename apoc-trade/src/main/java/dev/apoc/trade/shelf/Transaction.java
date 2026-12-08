package dev.apoc.trade.shelf;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.wallet.Accounts;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * What a purchase can change, kept so it can be put back: the buyer's inventory (main, armour, off hand), experience
 * and account, and the item entities that appear while it runs (a reward drops what does not fit). Everything happens
 * on the server thread inside one call, so whatever item appears meanwhile is the purchase's.
 *
 * <p>Not covered, so not undone: what another mod's cost or reward type changes elsewhere, and what a function reward
 * runs. Prices and goods written with the lib's own types and apoc-trade's are covered.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Transaction implements AutoCloseable {
    private static @Nullable Transaction active;

    private final ServerPlayer player;
    private final List<ItemStack> inventory;
    private final int level;
    private final float progress;
    private final int total;
    private final Accounts.Snapshot account;
    private final List<Entity> spawned = new ArrayList<>();

    private Transaction(ServerPlayer player) {
        this.player = player;
        Inventory inv = player.getInventory();
        this.inventory = new ArrayList<>(inv.getContainerSize());
        for (int i = 0; i < inv.getContainerSize(); i++) inventory.add(inv.getItem(i).copy());
        this.level = player.experienceLevel;
        this.progress = player.experienceProgress;
        this.total = player.totalExperience;
        this.account = Accounts.get(player.server).snapshot(player.getUUID());
    }

    static Transaction begin(ServerPlayer player) {
        if (active != null) throw new IllegalStateException("a purchase is already running for " + active.player.getGameProfile().getName());
        Transaction tx = new Transaction(player);
        active = tx;
        return tx;
    }

    /** Puts everything back as it was when the purchase began. */
    void rollback() {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) inv.setItem(i, inventory.get(i).copy());
        inv.setChanged();
        player.setExperienceLevels(level);
        player.experienceProgress = progress;
        player.totalExperience = total;
        Accounts.get(player.server).restore(account);
        for (Entity e : spawned) e.discard();
        spawned.clear();
    }

    @Override
    public void close() {
        if (active == this) active = null;
    }

    /**
     * In single player the integrated server and the client share this class, so only the server's own joins in the
     * buyer's level, on the server thread, count.
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Transaction tx = active;
        if (tx == null || !tx.player.server.isSameThread() || event.getLevel() != tx.player.level()) return;
        if (!event.loadedFromDisk() && event.getEntity() instanceof ItemEntity) tx.spawned.add(event.getEntity());
    }
}
