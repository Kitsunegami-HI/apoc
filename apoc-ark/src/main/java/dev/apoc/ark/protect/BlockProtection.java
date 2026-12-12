package dev.apoc.ark.protect;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.cabin.CabinGuard;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkState;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Ark block protection (design doc, "core guardrails"; the mod's own job, on by default). The ark's dimensions are split
 * in two. The free-build zones ({@link FreeBuildZone}; the round city in the middle) are left alone, as in any other
 * world. The rest is the hull: there only builders ({@link ArkBuilders}) place, break and change blocks. Everyone else
 * still uses what {@link #USABLE_BY_NON_BUILDERS} lists (doors, chests, workstations) and the infirmary's beds, and
 * nothing that is not a player changes a hull block on its own: mob griefing is off there and explosions break no hull
 * block. With no zone configured, the ark's dimensions are hull throughout.
 *
 * <p>The events cover players, mobs and explosions. Mixins into vanilla catch what changes blocks without them:
 * {@code ServerLevel#mayInteract} and {@code Player#mayUseItemAt} (spawn protection's checks: breaking, buckets,
 * projectiles, item frames, and Logos's player casts); {@code Level#destroyBlock} when an entity is named as the
 * breaker (withers, ravagers, Logos's non-player casters). And since a free-build zone borders the hull, what a
 * non-builder sets going there must not reach across: pistons, fluids and dispensers outside the hull may not change it.
 *
 * <p>The cabins' dimension is one of the ark's, but none of it is hull: each cabin is its owner's ({@link CabinGuard},
 * which the mixins' questions are passed on to there).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class BlockProtection {
    /** Blocks anyone may right-click on the ark, builder or not. Data, so a pack adds its own. */
    public static final TagKey<Block> USABLE_BY_NON_BUILDERS = TagKey.create(Registries.BLOCK, ApocArk.id("usable_by_non_builders"));

    /** Set while vanilla's use-item-on packet asks {@code mayInteract}: that click is sorted out by {@link #onRightClick}. */
    private static final ThreadLocal<Boolean> USE_PACKET = ThreadLocal.withInitial(() -> false);

    private BlockProtection() {}

    /**
     * Whether the block at {@code pos} is protected: in an ark dimension, outside every free-build zone (the hull).
     * Always false on the client.
     */
    public static boolean protects(LevelAccessor level, BlockPos pos) {
        if (level.isClientSide() || !(level instanceof Level l)) return false;
        ArkConfig.Rules rules = ArkConfig.rules();
        return rules.protectBlocks() && rules.isArk(l.dimension()) && !ArkDimension.isCabins(l.dimension()) && !rules.inFreeBuildZone(l.dimension(), pos);
    }

    /** Whether {@code level} is the cabins' dimension, on the server: there {@link CabinGuard} answers. */
    private static boolean cabins(Level level) {
        return !level.isClientSide() && ArkDimension.isCabins(level.dimension());
    }

    /**
     * Whether {@code actor} may change the block at {@code pos}. A projectile, primed TNT or the like counts as whoever
     * owns it. Only a builder may where blocks are protected; a change with no actor (redstone, growth, a dispenser) is
     * left alone.
     */
    public static boolean mayEdit(@Nullable Entity actor, LevelAccessor level, BlockPos pos) {
        if (!protects(level, pos)) return true;
        Entity who = actor;
        if (who instanceof TraceableEntity traceable && traceable.getOwner() != null) who = traceable.getOwner();
        return who instanceof Player player && ArkBuilders.isBuilder(player);
    }

    /**
     * {@code mayInteract} as the mixin answers it: false for a non-builder at a protected block. In the cabins, false
     * but in the player's own room and its walls.
     */
    public static boolean refusesInteract(Player player, Level level, BlockPos pos) {
        if (USE_PACKET.get()) return false;
        return cabins(level) ? !CabinGuard.mayTouch(player, level, pos) : !mayEdit(player, level, pos);
    }

    /**
     * {@code mayUseItemAt} as the mixin answers it: the spot next to the block clicked, where a bucket's fluid or a
     * spawn egg's mob would go. As {@link #refusesInteract}, but in the cabins only inside the player's own room.
     */
    public static boolean refusesUseAt(Player player, Level level, BlockPos pos) {
        return cabins(level) ? !CabinGuard.mayEdit(player, level, pos) : refusesInteract(player, level, pos);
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
    public static boolean refusesDestroy(Level level, BlockPos pos, Entity breaker) {
        if (cabins(level)) return !level.getBlockState(pos).is(BlockTags.FIRE) && !CabinGuard.mayEdit(breaker, level, pos);
        return protects(level, pos) && !level.getBlockState(pos).is(BlockTags.FIRE) && !mayEdit(breaker, level, pos);
    }

    /**
     * A piston outside the hull moving a hull block, moving a block onto the hull, breaking a hull block, or pushing its
     * head onto the hull, as the mixin answers it from the resolver vanilla moves by. A piston on the hull is the
     * builders' own and moves what it likes.
     */
    public static boolean refusesPistonMove(Level level, BlockPos piston, Direction facing, boolean extending, PistonStructureResolver moves) {
        if (!mayGuard(level) || protects(level, piston)) return false;
        if (extending && protects(level, piston.relative(facing))) return true;
        Direction motion = extending ? facing : facing.getOpposite();
        for (BlockPos pos : moves.getToPush()) {
            if (protects(level, pos) || protects(level, pos.relative(motion))) return true;
        }
        for (BlockPos pos : moves.getToDestroy()) {
            if (protects(level, pos)) return true;
        }
        return false;
    }

    /** Fluid from outside the hull spreading onto it, as the mixin answers it. On the fluid tick path: cheap when off. */
    public static boolean refusesFlow(Level level, BlockPos from, BlockPos to) {
        return mayGuard(level) && protects(level, to) && !protects(level, from);
    }

    /** A dispenser outside the hull acting on the hull block in front of it (placing, pouring, lighting, shearing). */
    public static boolean refusesDispense(Level level, BlockPos dispenser, Direction facing) {
        if (cabins(level)) return CabinGuard.refusesDispense(level, dispenser);
        return mayGuard(level) && protects(level, dispenser.relative(facing)) && !protects(level, dispenser);
    }

    /** Whether {@code level} could hold a protected block at all: the quick test before anything per block. */
    private static boolean mayGuard(Level level) {
        if (level.isClientSide()) return false;
        ArkConfig.Rules rules = ArkConfig.rules();
        return rules.protectBlocks() && !rules.arkDimensions().isEmpty() && rules.isArk(level.dimension());
    }

    @SubscribeEvent
    static void onBreak(BlockEvent.BreakEvent event) {
        if (!mayEdit(event.getPlayer(), event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    /** A bed or door is placed whole or not at all: any block of it on the hull refuses the lot. */
    @SubscribeEvent
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        // No entity: a dispenser, a growing plant. Those belong to whoever built them (dispensers aimed at the hull are
        // refused before they act).
        Entity entity = event.getEntity();
        if (entity == null) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot block : multi.getReplacedBlockSnapshots()) {
                if (!mayEdit(entity, event.getLevel(), block.getPos())) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (!mayEdit(entity, event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!mayEdit(event.getEntity(), event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onToolUse(BlockEvent.BlockToolModificationEvent event) {
        if (event.getPlayer() != null && !mayEdit(event.getPlayer(), event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    /**
     * A non-builder uses the blocks the tag lists, and the infirmary's beds (the only place aboard to set a respawn
     * point); nothing in hand acts on a block.
     */
    @SubscribeEvent
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (mayEdit(event.getEntity(), event.getLevel(), event.getPos())) return;
        event.setUseItem(TriState.FALSE);
        if (!usableByNonBuilders(event.getLevel(), event.getPos())) event.setUseBlock(TriState.FALSE);
        if (event.getItemStack().getItem() instanceof BlockItem) tell(event.getEntity());
    }

    private static boolean usableByNonBuilders(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(USABLE_BY_NON_BUILDERS)) return true;
        MinecraftServer server = level.getServer();
        return state.is(BlockTags.BEDS) && server != null && ArkState.get(server).inInfirmary(level.dimension(), pos);
    }

    @SubscribeEvent
    static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (mayEdit(event.getEntity(), event.getLevel(), event.getPos())) return;
        event.setCanceled(true);
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) tell(event.getEntity());
    }

    private static void tell(Player player) {
        player.displayClientMessage(Component.translatable("apoc_ark.protection.refused"), true);
    }

    /** Explosions on the hull hurt what they hit but break no block there, whoever set them off. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        event.getAffectedBlocks().removeIf(pos -> protects(level, pos));
    }

    /**
     * The griefing question names no block, so it goes by where the entity stands: free in a free-build zone, refused on
     * the hull. What it then breaks or places is checked again by the block's own position where vanilla says which
     * block (the place and destroy events, {@code destroyBlock} with a breaker, explosions).
     */
    @SubscribeEvent
    static void onGrief(EntityMobGriefingEvent event) {
        Entity entity = event.getEntity();
        if (event.canGrief() && !mayEdit(entity, entity.level(), entity.blockPosition())) event.setCanGrief(false);
    }

    @SubscribeEvent
    static void onLivingDestroy(LivingDestroyBlockEvent event) {
        if (!mayEdit(event.getEntity(), event.getEntity().level(), event.getPos())) event.setCanceled(true);
    }
}
