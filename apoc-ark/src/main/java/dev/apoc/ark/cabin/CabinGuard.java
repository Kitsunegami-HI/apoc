package dev.apoc.ark.cabin;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * The cabins' rules (design doc: ark, personal cabins; decision 73). In the cabins' dimension the hull's block
 * protection steps aside for these:
 *
 * <ul>
 *   <li>Blocks change only inside a room ({@link CabinPlot#inside}): the boundary round it and the empty sky between
 *   rooms are nobody's. The code checks the boundary only where blocks are placed, buckets are poured and entities come
 *   in; the boundary's own blocks stop fluids, pistons, growing plants and contraptions.</li>
 *   <li>A room is its owner's. Others in it are visitors: they walk and look. They place and break nothing, use no item
 *   on a block or an entity, open nothing but what {@code #apoc_ark:usable_by_visitors} lists (doors, and the lift to
 *   leave by), hit no entity and pick nothing up. A mob in the room (a sheep eating grass) changes blocks there.</li>
 *   <li>Blocks in {@code #apoc_ark:not_in_cabins} (shulker boxes; the pack adds compressed storage) are placed by
 *   nobody.</li>
 *   <li>Explosions break no blocks (as anywhere aboard).</li>
 *   <li>Each room holds so many entities ({@link CabinTier#cap}, what {@link CabinRoom#counts}): at the cap, nothing new
 *   comes in: no spawn egg, no breeding, nothing placed (armour stands, frames, carts, boats), nothing brought by the
 *   lift. A mob turning into another (a tadpole into a frog) is let through.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class CabinGuard {
    /** Blocks nobody places in a cabin. Data, so a pack adds its storage blocks. */
    public static final TagKey<Block> NOT_IN_CABINS = TagKey.create(Registries.BLOCK, ApocArk.id("not_in_cabins"));
    /** Blocks a visitor may use in somebody else's cabin. */
    public static final TagKey<Block> USABLE_BY_VISITORS = TagKey.create(Registries.BLOCK, ApocArk.id("usable_by_visitors"));

    /** Rooms where a mob is turning into another this tick, by plot: the new one comes in whatever the cap. */
    private static final Map<Integer, Long> CONVERTING = new HashMap<>();

    private CabinGuard() {}

    private static boolean inCabins(LevelAccessor level) {
        return level instanceof Level l && Cabins.inCabins(l);
    }

    /**
     * Whether {@code actor} may change the block at {@code pos} in the cabins: only inside a room; a player only in their
     * own, a projectile or primed TNT as whoever owns it, a mob only in the room it is in, nobody-in-particular (a
     * dispenser, a plant growing) anywhere inside.
     */
    public static boolean mayEdit(@Nullable Entity actor, Level level, BlockPos pos) {
        CabinState.Cabin room = Cabins.roomAt(level, pos).orElse(null);
        if (room == null) return false;
        Entity who = actor;
        if (who instanceof TraceableEntity traceable && traceable.getOwner() != null) who = traceable.getOwner();
        if (who == null) return true;
        if (who instanceof Player player) return player.getUUID().equals(room.owner());
        return Cabins.roomAt(level, who.blockPosition()).orElse(null) == room;
    }

    /**
     * Spawn protection's question in the cabins: whether {@code player} works on the block at {@code pos}. Their own room
     * and its walls (a bucket poured against a wall asks about the wall; the bucket's water goes only inside,
     * {@link #mayEdit}).
     */
    public static boolean mayTouch(Player player, Level level, BlockPos pos) {
        return Cabins.shellAt(level, pos).map(c -> c.owner().equals(player.getUUID())).orElse(false);
    }

    /** Whether {@code player} is the owner of the cabin whose plot holds {@code pos}. */
    private static boolean owns(Player player, Level level, BlockPos pos) {
        return Cabins.plotAt(level, pos).map(c -> c.owner().equals(player.getUUID())).orElse(false);
    }

    /** A dispenser holding a block nobody places in the cabins does not fire there. */
    public static boolean refusesDispense(Level level, BlockPos dispenser) {
        if (!(level.getBlockEntity(dispenser) instanceof DispenserBlockEntity box)) return false;
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (box.getItem(i).getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().is(NOT_IN_CABINS)) return true;
        }
        return false;
    }

    /** Items that put an entity down: at the cap they are not used up for nothing. */
    static boolean placesEntity(ItemStack stack) {
        return stack.getItem() instanceof SpawnEggItem || stack.getItem() instanceof ArmorStandItem || stack.getItem() instanceof HangingEntityItem
                || stack.getItem() instanceof MinecartItem || stack.getItem() instanceof BoatItem || stack.getItem() instanceof EndCrystalItem;
    }

    private static void tell(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args), true);
    }

    private static void tellFull(Player player, CabinState.Cabin room) {
        tell(player, "apoc_ark.cabin.full", room.tier().cap());
    }

    // ---- Blocks.

    @SubscribeEvent
    static void onBreak(BlockEvent.BreakEvent event) {
        if (inCabins(event.getLevel()) && !mayEdit(event.getPlayer(), (Level) event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!inCabins(event.getLevel())) return;
        Level level = (Level) event.getLevel();
        Entity entity = event.getEntity();
        boolean refused = false;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot block : multi.getReplacedBlockSnapshots()) refused |= !mayEdit(entity, level, block.getPos());
        } else {
            refused = !mayEdit(entity, level, event.getPos());
        }
        if (event.getPlacedBlock().is(NOT_IN_CABINS)) {
            refused = true;
            if (entity instanceof Player player) tell(player, "apoc_ark.cabin.not_this_block");
        }
        if (refused) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (inCabins(event.getLevel()) && !mayEdit(event.getEntity(), (Level) event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onToolUse(BlockEvent.BlockToolModificationEvent event) {
        if (inCabins(event.getLevel()) && event.getPlayer() != null && !mayEdit(event.getPlayer(), (Level) event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onLivingDestroy(LivingDestroyBlockEvent event) {
        if (inCabins(event.getEntity().level()) && !mayEdit(event.getEntity(), event.getEntity().level(), event.getPos())) event.setCanceled(true);
    }

    /** No explosion breaks a block in the cabins, whoever set it off. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (inCabins(event.getLevel())) event.getAffectedBlocks().clear();
    }

    // ---- Hands.

    /**
     * The owner uses what they like in their own room (where things go is checked when they go there). Anyone else uses
     * no item on a block, and only the blocks visitors may use. At the cap, nothing that puts an entity down is used.
     */
    @SubscribeEvent
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (!inCabins(level)) return;
        Player player = event.getEntity();
        if (!owns(player, level, event.getPos())) {
            event.setUseItem(TriState.FALSE);
            boolean usable = level.getBlockState(event.getPos()).is(USABLE_BY_VISITORS);
            if (!usable) event.setUseBlock(TriState.FALSE);
            if (!usable || !event.getItemStack().isEmpty()) tell(player, "apoc_ark.cabin.visitor");
            return;
        }
        if (placesEntity(event.getItemStack())) {
            CabinState.Cabin room = Cabins.plotAt(level, event.getPos()).orElseThrow();
            if (CabinRoom.counted(level, room.plot(), room.tier()).size() >= room.tier().cap()) {
                event.setCanceled(true);
                tellFull(player, room);
            }
        }
    }

    /** An item used into the air (a boat on water, an egg into water): a visitor's that puts an entity down, or one at the cap, is not. */
    @SubscribeEvent
    static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        Level level = event.getLevel();
        if (!inCabins(level) || !placesEntity(event.getItemStack())) return;
        Player player = event.getEntity();
        CabinState.Cabin room = Cabins.plotAt(level, player.blockPosition()).orElse(null);
        if (room == null || !room.owner().equals(player.getUUID())) {
            event.setCanceled(true);
            tell(player, "apoc_ark.cabin.visitor");
        } else if (CabinRoom.counted(level, room.plot(), room.tier()).size() >= room.tier().cap()) {
            event.setCanceled(true);
            tellFull(player, room);
        }
    }

    @SubscribeEvent
    static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        Level level = event.getLevel();
        if (!inCabins(level) || owns(event.getEntity(), level, event.getPos())) return;
        event.setCanceled(true);
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) tell(event.getEntity(), "apoc_ark.cabin.visitor");
    }

    /** Visitors use nothing on an entity (no chest cart opened, no animal led off). The owner's spawn eggs wait for room. */
    @SubscribeEvent
    static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (refusesEntityUse(event.getEntity(), event.getTarget(), event.getItemStack())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onEntityInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (refusesEntityUse(event.getEntity(), event.getTarget(), event.getItemStack())) event.setCanceled(true);
    }

    private static boolean refusesEntityUse(Player player, Entity target, ItemStack stack) {
        Level level = target.level();
        if (!inCabins(level)) return false;
        CabinState.Cabin room = Cabins.plotAt(level, target.blockPosition()).orElse(null);
        if (room == null || !room.owner().equals(player.getUUID())) {
            tell(player, "apoc_ark.cabin.visitor");
            return true;
        }
        if (stack.getItem() instanceof SpawnEggItem && CabinRoom.counted(level, room.plot(), room.tier()).size() >= room.tier().cap()) {
            tellFull(player, room);
            return true;
        }
        return false;
    }

    @SubscribeEvent
    static void onAttack(AttackEntityEvent event) {
        Entity target = event.getTarget();
        if (!inCabins(target.level()) || target instanceof Player) return;
        if (!owns(event.getEntity(), target.level(), target.blockPosition())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onPickup(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        if (inCabins(player.level()) && !owns(player, player.level(), event.getItemEntity().blockPosition())) event.setCanPickup(TriState.FALSE);
    }

    // ---- Entities coming in.

    /**
     * Nothing comes in outside a room, and nothing that counts comes in at the cap. Players come and go by the lifts
     * (and an operator's {@code /tp}); what was saved there is there already.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onJoin(EntityJoinLevelEvent event) {
        Level level = event.getLevel();
        Entity entity = event.getEntity();
        if (event.loadedFromDisk() || !inCabins(level) || entity instanceof Player) return;
        CabinState.Cabin room = Cabins.roomAt(level, entity.blockPosition()).orElse(null);
        if (room == null) {
            event.setCanceled(true);
            return;
        }
        if (!CabinRoom.counts(entity) || CabinRoom.counted(level, room.plot(), room.tier()).size() < room.tier().cap()) return;
        Long converting = CONVERTING.get(room.plot().index());
        if (converting != null && converting == level.getGameTime()) {
            CONVERTING.remove(room.plot().index());
            return;
        }
        event.setCanceled(true);
    }

    /** At the cap, no young are born. */
    @SubscribeEvent
    static void onBreed(BabyEntitySpawnEvent event) {
        Entity parent = event.getParentA();
        Level level = parent.level();
        if (!inCabins(level)) return;
        Cabins.roomAt(level, parent.blockPosition()).ifPresent(room -> {
            if (CabinRoom.counted(level, room.plot(), room.tier()).size() >= room.tier().cap()) {
                event.setCanceled(true);
                if (event.getCausedByPlayer() != null) tellFull(event.getCausedByPlayer(), room);
            }
        });
    }

    /** A mob turning into another takes its own place: noted, so that the new one comes in whatever the cap. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onConvert(LivingConversionEvent.Pre event) {
        Level level = event.getEntity().level();
        if (event.isCanceled() || !(level instanceof ServerLevel) || !inCabins(level)) return;
        Cabins.roomAt(level, event.getEntity().blockPosition()).ifPresent(room -> CONVERTING.put(room.plot().index(), level.getGameTime()));
    }

    /** For the GameTests: whether {@code state} is part of a cabin's boundary or its lift. */
    public static boolean boundary(BlockState state) {
        return state.is(ArkBlocks.CABIN_WALL.get()) || state.is(ArkBlocks.CABIN_SKYLIGHT.get()) || state.is(ArkBlocks.CABIN_LIFT.get());
    }

    /** The cabin {@code player} is standing in, if any. */
    public static Optional<CabinState.Cabin> standingIn(Player player) {
        return Cabins.shellAt(player.level(), player.blockPosition());
    }
}
