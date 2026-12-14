package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.Nullable;

/**
 * Every player's few slots that death does not touch: apoc-raid's secure box. apoc-gear draws them on its inventory
 * screen; without a provider there are none. Lib 1.17.0.
 */
public interface SecureStorage {
    /**
     * {@code player}'s box, on either side (a client's copy is filled by the menu that shows it); null without a provider.
     * What it refuses (what holds things itself) it refuses as an item handler.
     */
    @Nullable
    IItemHandlerModifiable box(Player player);

    /** How many of the box's slots are in use now; those past it keep what is in them, out of use. 0: no boxes. */
    int usable();

    /** Whether {@code player} may use their box now (nothing refuses it: being downed may). On the server. */
    boolean mayOpen(ServerPlayer player);

    SecureStorage ABSENT = new SecureStorage() {
        @Override
        public @Nullable IItemHandlerModifiable box(Player player) {
            return null;
        }

        @Override
        public int usable() {
            return 0;
        }

        @Override
        public boolean mayOpen(ServerPlayer player) {
            return false;
        }
    };
    ServiceKey<SecureStorage> KEY = new ServiceKey<>(ApocLib.id("secure_storage"), SecureStorage.class, ABSENT);

    static SecureStorage get() {
        return ApocServices.get(KEY);
    }
}
