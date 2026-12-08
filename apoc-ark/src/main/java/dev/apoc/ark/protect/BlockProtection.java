package dev.apoc.ark.protect;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Ark block protection (design doc, "core guardrails"; the mod's own job, on by default). In the ark's dimensions only
 * builders ({@link ArkBuilders}) place, break and change blocks. Everyone else still uses what
 * {@link #USABLE_BY_NON_BUILDERS} lists (doors, chests, workstations), and nothing that is not a player changes a block
 * on its own: mob griefing is off there and explosions break nothing.
 *
 * <p>The events cover players, mobs and explosions. Two mixins into vanilla catch what changes blocks without them:
 * {@code ServerLevel#mayInteract} (spawn protection's check: breaking, buckets, projectiles, and Logos's player casts)
 * and {@code Level#destroyBlock} when an entity is named as the breaker (withers, ravagers, Logos's non-player casters).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class BlockProtection {
    /** Blocks anyone may right-click on the ark, builder or not. Data, so a pack adds its own. */
    public static final TagKey<Block> USABLE_BY_NON_BUILDERS = TagKey.create(Registries.BLOCK, ApocArk.id("usable_by_non_builders"));

    /** Set while vanilla's use-item-on packet asks {@code mayInteract}: that click is sorted out by {@link #onRightClick}. */
    private static final ThreadLocal<Boolean> USE_PACKET = ThreadLocal.withInitial(() -> false);

    private BlockProtection() {}

    /** Whether blocks in {@code level} are protected (always false on the client). */
    public static boolean protects(LevelAccessor level) {
        if (level.isClientSide() || !(level instanceof Level l)) return false;
        ArkConfig.Rules rules = ArkConfig.rules();
        return rules.protectBlocks() && rules.isArk(l.dimension());
    }

    /**
     * Whether {@code actor} may change blocks in {@code level}. A projectile, primed TNT or the like counts as whoever
     * owns it. Only a builder may where blocks are protected; a change with no actor (redstone, growth, a dispenser) is
     * left alone.
     */
    public static boolean mayEdit(@Nullable Entity actor, LevelAccessor level) {
        if (!protects(level)) return true;
        Entity who = actor;
        if (who instanceof TraceableEntity traceable && traceable.getOwner() != null) who = traceable.getOwner();
        return who instanceof Player player && ArkBuilders.isBuilder(player);
    }

    /** {@code mayInteract} as the mixin answers it: false for a non-builder where blocks are protected. */
    public static boolean refusesInteract(Player player, Level level) {
        return !USE_PACKET.get() && !mayEdit(player, level);
    }

    /**
     * Runs {@code check} the way vanilla's use-item-on packet asks {@code mayInteract}: protection steps aside there,
     * so that a non-builder's click reaches {@link #onRightClick}, which lets doors and chests open.
     */
    public static boolean asUsePacket(BooleanSupplier check) {
        boolean outer = USE_PACKET.get();
        USE_PACKET.set(true);
        try {
            return check.getAsBoolean();
        } finally {
            USE_PACKET.set(outer);
        }
    }

    /** {@code Level#destroyBlock} with an entity named as the breaker, as the mixin answers it. Fire may always go out. */
    public static boolean refusesDestroy(Level level, BlockState state, Entity breaker) {
        return !state.is(BlockTags.FIRE) && !mayEdit(breaker, level);
    }

    @SubscribeEvent
    static void onBreak(BlockEvent.BreakEvent event) {
        if (!mayEdit(event.getPlayer(), event.getLevel())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        // No entity: a dispenser, a growing plant. Those belong to whoever built them.
        if (event.getEntity() != null && !mayEdit(event.getEntity(), event.getLevel())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!mayEdit(event.getEntity(), event.getLevel())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onToolUse(BlockEvent.BlockToolModificationEvent event) {
        if (event.getPlayer() != null && !mayEdit(event.getPlayer(), event.getLevel())) event.setCanceled(true);
    }

    /** A non-builder uses the blocks the tag lists, and nothing in hand acts on a block. */
    @SubscribeEvent
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (mayEdit(event.getEntity(), event.getLevel())) return;
        event.setUseItem(TriState.FALSE);
        if (!event.getLevel().getBlockState(event.getPos()).is(USABLE_BY_NON_BUILDERS)) event.setUseBlock(TriState.FALSE);
        if (event.getItemStack().getItem() instanceof BlockItem) tell(event.getEntity());
    }

    @SubscribeEvent
    static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (mayEdit(event.getEntity(), event.getLevel())) return;
        event.setCanceled(true);
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) tell(event.getEntity());
    }

    private static void tell(Player player) {
        player.displayClientMessage(Component.translatable("apoc_ark.protection.refused"), true);
    }

    /** Explosions in the ark hurt what they hit but break no block, whoever set them off. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (protects(event.getLevel())) event.getAffectedBlocks().clear();
    }

    @SubscribeEvent
    static void onGrief(EntityMobGriefingEvent event) {
        if (event.canGrief() && !mayEdit(event.getEntity(), event.getEntity().level())) event.setCanGrief(false);
    }

    @SubscribeEvent
    static void onLivingDestroy(LivingDestroyBlockEvent event) {
        if (!mayEdit(event.getEntity(), event.getEntity().level())) event.setCanceled(true);
    }
}
