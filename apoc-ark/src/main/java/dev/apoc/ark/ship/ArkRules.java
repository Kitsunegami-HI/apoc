package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * The ark's own rules, beside the hull protection: only the infirmary's beds set a respawn point, and lava lights
 * nothing (with {@code FireBlockMixin}: fire does not spread). Explosions break nothing on the hull (block protection);
 * in the free-build zones they do, as anywhere (decision 14).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkRules {
    private ArkRules() {}

    /**
     * A bed (or anything else) setting a respawn point in an ark dimension, outside the infirmary, is refused. Forced
     * spawn points ({@code /spawnpoint}) and clearing one are left alone.
     */
    @SubscribeEvent
    static void onSetSpawn(PlayerSetSpawnEvent event) {
        if (event.isForced() || event.getNewSpawn() == null) return;
        if (!ArkConfig.rules().isArk(event.getSpawnLevel())) return;
        MinecraftServer server = event.getEntity().getServer();
        if (server == null || ArkState.get(server).inInfirmary(event.getSpawnLevel(), event.getNewSpawn())) return;
        event.setCanceled(true);
        event.getEntity().displayClientMessage(Component.translatable("apoc_ark.respawn.infirmary_only"), true);
    }

    /** Lava sets nothing alight on the ark. */
    @SubscribeEvent
    static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof Level level && ArkDimension.isArk(level) && event.getNewState().getBlock() instanceof BaseFireBlock) {
            event.setNewState(event.getOriginalState());
        }
    }
}
