package dev.apoc.companion.recruit;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.shop.Shopfront;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;

/**
 * 千两's screen at her stall, while she keeps shop: her greeting, her price, the player's balance, and two buttons: trade
 * ({@link #TRADE}: her shop, apoc-trade's 千両屋 through {@link Shopfront}, in place of this screen) and take her on
 * ({@link #HIRE}; {@link Recruiting#hire} decides on the server). How the last try to take her on went comes back to the
 * screen as {@link #outcome()}. Without slots: nothing moves through it.
 */
public final class RecruitMenu extends AbstractContainerMenu {
    /** Menu button: pay her price and take her on. */
    public static final int HIRE = 0;
    /** Menu button: her shop. */
    public static final int TRADE = 1;

    private final @Nullable CompanionEntity her;
    private final long price, balance;
    /** Whether she has a shop to open (apoc-trade is installed). */
    private final boolean trades;
    /** The last try's {@link Recruiting.Outcome}, its ordinal plus one; 0 before any. */
    private final DataSlot outcome = DataSlot.standalone();

    public RecruitMenu(int id, Inventory inventory, @Nullable CompanionEntity her, long price, long balance, boolean trades) {
        super(ApocCompanion.RECRUIT_MENU.get(), id);
        this.her = her;
        this.price = price;
        this.balance = balance;
        this.trades = trades;
        addDataSlot(outcome);
    }

    public static RecruitMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        CompanionEntity her = inventory.player.level().getEntity(buf.readVarInt()) instanceof CompanionEntity c ? c : null;
        long price = buf.readVarLong(), balance = buf.readVarLong();
        boolean trades = buf.readBoolean();
        return new RecruitMenu(id, inventory, her, price, balance, trades);
    }

    /** Whether she has a shop to open here. */
    public boolean trades() {
        return trades;
    }

    public @Nullable CompanionEntity her() {
        return her;
    }

    /** Her price, and the player's balance, as they were when the screen opened. */
    public long price() {
        return price;
    }

    public long balance() {
        return balance;
    }

    /** How the last try went; null before any. */
    public @Nullable Recruiting.Outcome outcome() {
        return outcome.get() == 0 ? null : Recruiting.Outcome.byOrdinal(outcome.get() - 1);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (her == null || !(player instanceof ServerPlayer server)) return false;
        if (id == TRADE) {
            Shopfront shop = Shopfront.get();
            if (!shop.present() || !Shopfront.dealing(server, her)) return false;
            shop.open(server, her);
            return true;
        }
        if (id != HIRE) return false;
        Recruiting.Outcome result = Recruiting.hire(server, her);
        outcome.set(result.ordinal() + 1);
        if (result.ok()) server.closeContainer();
        else server.displayClientMessage(Recruiting.told(result, server), false);
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return her != null && her.isAlive() && !her.downed() && her.keepsShop() && her.getOwnerUUID() == null
                && player.distanceToSqr(her) < Recruiting.NEAR * Recruiting.NEAR;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
