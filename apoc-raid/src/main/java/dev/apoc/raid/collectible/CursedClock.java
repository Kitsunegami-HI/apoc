package dev.apoc.raid.collectible;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.sortie.RiskZones;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Extraction-shooter "bad luck clock" curse for {@link Collectibles#GILDED_MANTEL_CLOCK}: carrying it in a player's
 * regular inventory (not safely stashed in the Secure Box) inside a risk zone causes it to chime ominously on the
 * hour or periodically, posting a loud {@link NoiseEvent} that lures nearby infected and bandits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class CursedClock {
    public static final float CHIME_LOUDNESS = 24.0f;
    public static final int PERIOD_TICKS = 1200;

    private CursedClock() {}

    public static boolean carriesClock(Player player) {
        if (player.getOffhandItem().is(Collectibles.GILDED_MANTEL_CLOCK.item().get())) return true;
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack s = player.getInventory().items.get(i);
            if (s.is(Collectibles.GILDED_MANTEL_CLOCK.item().get())) return true;
        }
        return false;
    }

    /** Triggers the backpack chime immediately (exposed for deterministic GameTests). */
    public static boolean chimeNow(ServerPlayer player) {
        if (!carriesClock(player)) return false;
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0f, 0.85f);
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.8f, 0.72f);
        NoiseEvent.post(level, player.position(), CHIME_LOUDNESS, ApocRaid.id("cursed_clock"), player);
        player.displayClientMessage(Component.translatable("apoc_raid.collectible.clock_curse"), true);
        return true;
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (player.tickCount % 20 != 0) return;
        ServerLevel level = player.serverLevel();
        if (!RiskZones.contains(level, player.blockPosition())) return;
        if (!carriesClock(player)) return;
        long offset = Math.floorMod(player.getUUID().hashCode(), PERIOD_TICKS);
        // With the daylight cycle stopped the hour never passes: a clock frozen on the hour would chime every second.
        boolean onHour = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) && level.getDayTime() % 1000L < 20L;
        boolean onInterval = (player.tickCount + offset) % PERIOD_TICKS < 20;
        if (onHour || onInterval) {
            chimeNow(player);
        }
    }
}
