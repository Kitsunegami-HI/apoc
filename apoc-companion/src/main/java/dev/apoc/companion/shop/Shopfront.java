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
