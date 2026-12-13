package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * The ark's own rules, beside the hull protection: only the infirmary's beds set a respawn point, and lava lights
 * nothing (with {@code FireBlockMixin}: fire does not spread). Explosions break nothing on the hull (block protection);
 * in the free-build zones they do, as anywhere (decision 14). Thunderstorms bring no skeleton horsemen. Non-builders may
 * use the infirmary's beds on the hull (block protection lets them). While the infirmary is out of action
 * ({@link HullModule#INFIRMARY}) its beds set no respawn point and the surgery beds aboard do not work.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkRules {
    /** What works aboard only while the infirmary does. */
    public static final TagKey<Block> NEEDS_INFIRMARY = TagKey.create(Registries.BLOCK, ApocArk.id("needs_infirmary"));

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
        if (server == null) return;
        if (!ArkState.get(server).inInfirmary(event.getSpawnLevel(), event.getNewSpawn())) {
            event.setCanceled(true);
            event.getEntity().displayClientMessage(Component.translatable("apoc_ark.respawn.infirmary_only"), true);
        } else if (!HullModules.working(server, HullModule.INFIRMARY)) {
            event.setCanceled(true);
            event.getEntity().displayClientMessage(Component.translatable("apoc_ark.module.infirmary_down_spawn"), true);
        }
    }

    /**
     * While the infirmary is out of action, what needs it ({@code #apoc_ark:needs_infirmary}: the surgery beds) cannot be
     * used anywhere aboard: nobody lies down on one, so nobody is operated on.
     */
    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (level.isClientSide() || !ArkConfig.rules().isArk(level.dimension())) return;
        if (!level.getBlockState(event.getPos()).is(NEEDS_INFIRMARY) || level.getServer() == null) return;
        if (HullModules.working(level.getServer(), HullModule.INFIRMARY)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        event.getEntity().displayClientMessage(Component.translatable("apoc_ark.module.infirmary_down_use"), true);
    }

    /**
     * Nothing spawns on the ark and no lightning strikes it (decision 33). Its biome lists no mobs, and thunder never
     * builds there (ServerLevelWeatherMixin), which already keeps thunderstorms' lightning and skeleton trap horses (the
     * horsemen) away; these are refused here too, whoever makes them: a trident's channeling, a command, another mod.
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !ArkDimension.isArk(event.getLevel())) return;
        if (event.getEntity() instanceof LightningBolt || (event.getEntity() instanceof SkeletonHorse horse && horse.isTrap())) {
            event.setCanceled(true);
        }
    }

    /** Lava sets nothing alight on the ark. */
    @SubscribeEvent
    static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof Level level && ArkDimension.isArk(level) && event.getNewState().getBlock() instanceof BaseFireBlock) {
            event.setNewState(event.getOriginalState());
        }
    }
}
