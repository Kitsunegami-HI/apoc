package dev.apoc.companion.recruit;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.reserve.Desk;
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
 * Her screen when a player talks to her while she is nobody's. Waiting aboard to be asked along ({@link #ask()}): one of
 * her greetings and the word to join ({@link #JOIN}; {@link Recruiting#enlist} decides on the server). Keeping shop, as
 * 千两 at her stall: her greeting, her price, the player's balance, and two buttons: trade
 * ({@link #TRADE}: her shop, apoc-trade's 千両屋 through {@link Shopfront}, in place of this screen) and take her on
 * ({@link #HIRE}; {@link Recruiting#hire} decides on the server). How the last try to take her on went comes back to the
 * screen as {@link #outcome()}. Without slots: nothing moves through it.
 */
public final class RecruitMenu extends AbstractContainerMenu {
    /** Menu button: pay her price and take her on. */
    public static final int HIRE = 0;
    /** Menu button: her shop. */
    public static final int TRADE = 1;
    /** Menu button: ask her along. */
    public static final int JOIN = 2;
    /** Menu buttons from here on: what one chose at the reserve's desk ({@link Desk#choice}). */
    public static final int CONTRACT = 10;

    public boolean desk() {
        return her != null && her.character().equals(Reserves.DESK) && !ask;
    }

    private final @Nullable CompanionEntity her;
    private final long price, balance;
    /** Whether she has a shop to open (apoc-trade is installed). */
    private final boolean trades;
    /** Whether she waits to be asked along (else she keeps shop), and the key of what she says first. */
    private final boolean ask;
    private final String greeting;
    /** What the reserve's desk has; nothing for anyone else. */
    private final Desk offers;
    /** The last try's {@link Recruiting.Outcome}, its ordinal plus one; 0 before any. */
    private final DataSlot outcome = DataSlot.standalone();

    /** Her screen at her stall, keeping shop. */
    public RecruitMenu(int id, Inventory inventory, @Nullable CompanionEntity her, long price, long balance, boolean trades) {
        this(id, inventory, her, price, balance, trades, false, "apoc_companion.recruit.greeting");
    }

    public RecruitMenu(int id, Inventory inventory, @Nullable CompanionEntity her, long price, long balance, boolean trades, boolean ask,
                       String greeting) {
        this(id, inventory, her, price, balance, trades, ask, greeting, Desk.CLOSED);
    }

    public RecruitMenu(int id, Inventory inventory, @Nullable CompanionEntity her, long price, long balance, boolean trades, boolean ask,
                       String greeting, Desk offers) {
        super(ApocCompanion.RECRUIT_MENU.get(), id);
        this.her = her;
        this.price = price;
        this.balance = balance;
        this.trades = trades;
        this.ask = ask;
        this.greeting = greeting;
        this.offers = offers;
        addDataSlot(outcome);
    }

    public static RecruitMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        CompanionEntity her = inventory.player.level().getEntity(buf.readVarInt()) instanceof CompanionEntity c ? c : null;
        long price = buf.readVarLong(), balance = buf.readVarLong();
        boolean trades = buf.readBoolean(), ask = buf.readBoolean();
        String greeting = buf.readUtf();
        return new RecruitMenu(id, inventory, her, price, balance, trades, ask, greeting, Desk.read(buf));
    }

    public Desk offers() {
        return offers;
    }

    /** Whether she has a shop to open here. */
    public boolean trades() {
        return trades;
    }

    /** Whether she waits to be asked along, not keeping shop. */
    public boolean ask() {
        return ask;
    }

    /** The translation key of what she says first. */
    public String greeting() {
        return greeting;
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
        if (desk()) {
            if (id == TRADE) {
                if (!trades || !Recruiting.atDesk(server, her)) return false;
                Shopfront.get().openReserve(server, her);
                return true;
            }
            int choice = id - CONTRACT;
            if (choice < 0 || choice >= offers.choices()) return false;
            return report(server, Recruiting.contract(server, her, offers, choice), offers.total(offers.role(choice), offers.kit(choice), offers.rank(choice)));
        }
        if (id == TRADE) {
            Shopfront shop = Shopfront.get();
            if (!shop.present() || !Shopfront.dealing(server, her)) return false;
            shop.open(server, her);
            return true;
        }
        if (id != HIRE && id != JOIN) return false;
        Recruiting.Outcome result = id == JOIN ? Recruiting.enlist(server, her) : Recruiting.hire(server, her);
        return report(server, result, price);
    }

    private boolean report(ServerPlayer server, Recruiting.Outcome result, long price) {
        outcome.set(result.ordinal() + 1);
        if (result.ok()) server.closeContainer();
        else server.displayClientMessage(Recruiting.told(result, server, price), false);
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return her != null && her.isAlive() && !her.downed() && (her.keepsShop() || her.candidate()) && her.getOwnerUUID() == null
                && player.distanceToSqr(her) < Recruiting.NEAR * Recruiting.NEAR;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
