package dev.apoc.trade.shelf;

import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.research.UnlockTypes;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.TradeRewards;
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
 * What a purchase can change, kept so it can be put back: the buyer's inventory (main, armour, off hand), experience,
 * account and research notes, and the item entities that appear while it runs (a reward drops what does not fit). Everything happens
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
    private final int notes;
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
        this.notes = Unlocks.notes(player);
    }

    /**
     * Whether a rollback undoes everything {@code cost} can change: the lib's money, items and levels, research notes,
     * and the lib's combinations of them. Another mod's cost type may change things elsewhere.
     */
    public static boolean undoes(Cost cost) {
        if (cost instanceof Costs.Money || cost instanceof Costs.Items || cost instanceof Costs.ExperienceLevels
                || cost instanceof UnlockTypes.NotesCost) return true;
        if (cost instanceof Costs.AllOf all) return all.costs().stream().allMatch(Transaction::undoes);
        if (cost instanceof Costs.AnyOf any) return any.costs().stream().allMatch(Transaction::undoes);
        if (cost instanceof Costs.Fallback fallback) return undoes(fallback.primary()) && undoes(fallback.fallback());
        return false;
    }

    /**
     * Whether a rollback undoes everything {@code reward} can change: items, experience, money and research notes, and the lib's
     * {@code apoc:all} of them. Not {@code apoc:function} (what a function runs stays done), nor another mod's type.
     */
    public static boolean undoes(Reward reward) {
        if (reward instanceof Rewards.Give || reward instanceof Rewards.Experience || reward instanceof TradeRewards.Money
                || reward instanceof UnlockTypes.Notes) return true;
        if (reward instanceof Rewards.All all) return all.rewards().stream().allMatch(Transaction::undoes);
        if (reward instanceof TradeRewards.Chance maybe) return undoes(maybe.reward());
        return false;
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
        Unlocks.setNotes(player, notes);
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
