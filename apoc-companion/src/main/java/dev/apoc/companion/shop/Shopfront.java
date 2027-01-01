package dev.apoc.companion.shop;

import dev.apoc.companion.CompanionEntity;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

/**
 * 千两's shop, which apoc-trade keeps (千両屋's shelf, her trust, what she buys; design doc: the trader): asking her to trade
 * at her stall opens it, and once she is someone's it lets her out ({@link #letOut}). Without apoc-trade there is no shop
 * ({@link #NONE}); with it, {@code compat.trade}.
 */
public interface Shopfront {
    /** Whether there is a shop to open. */
    boolean present();

    /** Opens her shop for {@code player} at the stall {@code her} keeps, while he may go on dealing with her there ({@link #dealing}). */
    void open(ServerPlayer player, CompanionEntity her);

    /**
     * Opens the doors of the stall {@code her} stands in, if she stands in one with them shut: no longer its keeper, she goes
     * where her player does. She leaves them open.
     */
    default void letOut(CompanionEntity her) {}

    /** Opens the reserve's shop and its commissions for {@code player}, at the desk {@code her} keeps. */
    default void openReserve(ServerPlayer player, CompanionEntity her) {}

    /** How far the reserve trusts {@code player}, from 1 on. */
    default int trust(ServerPlayer player) {
        return 1;
    }

    /** That in words, with what is wanting for the next level. */
    default java.util.Optional<net.minecraft.network.chat.Component> trustLine(ServerPlayer player) {
        return java.util.Optional.empty();
    }

    /** {@code player} brought one of the reserve home, {@code alive} or not, which is worth {@code trust}: what to tell him if that is another level. */
    default java.util.Optional<net.minecraft.network.chat.Component> broughtHome(ServerPlayer player, int trust, boolean alive) {
        return java.util.Optional.empty();
    }

    /** What {@code stack} costs in the shops; 0 if nobody knows. */
    default double retail(net.minecraft.world.item.ItemStack stack) {
        return 0;
    }

    /** No shop: nothing to open. */
    Shopfront NONE = new Shopfront() {
        @Override
        public boolean present() {
            return false;
        }

        @Override
        public void open(ServerPlayer player, CompanionEntity her) {}
    };

    /** Whether {@code player} may go on dealing with {@code her} at her stall: she keeps it, is nobody's, up and near him. */
    static boolean dealing(ServerPlayer player, CompanionEntity her) {
        return her.isAlive() && !her.downed() && her.keepsShop() && her.getOwnerUUID() == null && player.level() == her.level()
                && player.distanceToSqr(her) < dev.apoc.companion.recruit.Recruiting.NEAR * dev.apoc.companion.recruit.Recruiting.NEAR;
    }

    /** apoc-trade's, if it is installed; else {@link #NONE}. */
    static Shopfront get() {
        return Holder.get();
    }

    /** For GameTests: {@code shopfront} in place of apoc-trade's until called again with null. */
    static void use(@Nullable Shopfront shopfront) {
        Holder.override = shopfront;
    }

    final class Holder {
        private static volatile @Nullable Shopfront override;
        private static @Nullable Shopfront chosen;

        private Holder() {}

        static Shopfront get() {
            Shopfront o = override;
            if (o != null) return o;
            if (chosen == null) {
                chosen = ModList.get() != null && ModList.get().isLoaded("apoc_trade") ? dev.apoc.companion.compat.trade.TradeShop.create() : NONE;
            }
            return chosen;
        }
    }
}
