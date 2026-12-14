package dev.apoc.raid.secure;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.SecureStorage;
import dev.apoc.raid.RaidConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** The secure box, for apoc-gear's inventory screen (lib 1.17.0): the same box, by the same rules as its own menu. */
public final class SecureBoxStorage implements SecureStorage {
    public static final SecureBoxStorage INSTANCE = new SecureBoxStorage();

    private SecureBoxStorage() {}

    @Override
    public IItemHandlerModifiable box(Player player) {
        return SecureBox.of(player);
    }

    @Override
    public int usable() {
        return RaidConfig.secureSlots();
    }

    @Override
    public boolean mayOpen(ServerPlayer player) {
        return usable() > 0 && player.isAlive() && !player.isSpectator()
                && !PlayerActionEvent.check(player, SecureBoxMenu.OPEN).isCanceled();
    }
}
