package dev.apoc.facility.security;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.FacilityMilestones;
import dev.apoc.facility.jam.Jams;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.DoorJams;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * A security door or rolling shutter as one thing: both leaves of a double door, every shutter in a row. A lock on any
 * part locks all of it, and all of it opens together. A reader or exit button works the gate nearest to it, so each
 * goes beside its own.
 *
 * <p>An opened gate stays open until the sortie of whoever opened it ends, or the map is refreshed ({@link OpenGates});
 * with an auto-close time it closes after that instead. A gate with no lock and no reader is worked by hand.
 */
public final class SecurityGate {
    /** How far from its gate a reader or exit button can be, in blocks along each axis. */
    private static final int REACH = 3;
    /** The most panels under a shutter's housing, and housings to each side that open with it. */
    static final int PANELS = 4, ROW = 8;

    private static final ResourceLocation USE = ApocFacility.id("use_security_door");
    private static final ResourceLocation NOISE = ApocFacility.id("security_door_open");

    private final ServerLevel level;
    /** The leaves' lower halves, or the shutters' housings; the first is the one it was reached by. */
    private final List<BlockPos> parts;

    private SecurityGate(ServerLevel level, List<BlockPos> parts) {
        this.level = level;
        this.parts = parts;
    }

    private static boolean isGate(BlockState state) {
        Block block = state.getBlock();
        return block instanceof SecurityDoorBlock || block instanceof SecurityShutterTopBlock || block instanceof SecurityShutterBlock;
    }

    /** The housing over the shutter with a block at {@code pos}, either side; empty if it is no shutter, or has none left. */
    public static Optional<BlockPos> housing(Level level, BlockPos pos) {
        BlockPos at = pos.immutable();
        for (int i = 0; i < PANELS && level.getBlockState(at).getBlock() instanceof SecurityShutterBlock; i++) at = at.above();
        return level.getBlockState(at).getBlock() instanceof SecurityShutterTopBlock ? Optional.of(at) : Optional.empty();
    }

    /** The blocks of the shutter under {@code housing}, which is one of them. */
    public static List<BlockPos> shutter(Level level, BlockPos housing) {
        List<BlockPos> blocks = new ArrayList<>(List.of(housing));
        for (int i = 1; i <= PANELS && level.getBlockState(housing.below(i)).getBlock() instanceof SecurityShutterBlock; i++) blocks.add(housing.below(i));
        return blocks;
    }

    /** The gate with a block at {@code pos}; null if there is none (or it is a shutter panel or an upper half left alone). */
    public static @Nullable SecurityGate at(ServerLevel level, BlockPos pos) {
        BlockPos at = pos.immutable();
        for (int i = 0; i < PANELS && level.getBlockState(at).getBlock() instanceof SecurityShutterBlock; i++) at = at.above();
        BlockState state = level.getBlockState(at);
        List<BlockPos> parts = new ArrayList<>();
        if (state.getBlock() instanceof SecurityDoorBlock) {
            at = SecurityDoorBlock.lowerPos(at, state);
            if (!level.getBlockState(at).is(state.getBlock())) return null;
            parts.add(at);
            Direction facing = state.getValue(DoorBlock.FACING);
            DoorHingeSide hinge = state.getValue(DoorBlock.HINGE);
            BlockPos beside = at.relative(hinge == DoorHingeSide.LEFT ? facing.getClockWise() : facing.getCounterClockWise());
            BlockState other = level.getBlockState(beside);
            if (other.is(state.getBlock()) && other.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                    && other.getValue(DoorBlock.FACING) == facing && other.getValue(DoorBlock.HINGE) != hinge) {
                parts.add(beside);
            }
        } else if (state.getBlock() instanceof SecurityShutterTopBlock) {
            parts.add(at);
            Direction facing = state.getValue(SecurityShutterTopBlock.FACING);
            for (Direction side : List.of(facing.getClockWise(), facing.getCounterClockWise())) {
                for (int i = 1; i <= ROW; i++) {
                    BlockState next = level.getBlockState(at.relative(side, i));
                    if (!next.is(state.getBlock()) || next.getValue(SecurityShutterTopBlock.FACING) != facing) break;
                    parts.add(at.relative(side, i));
                }
            }
        }
        return parts.isEmpty() ? null : new SecurityGate(level, parts);
    }

    /** The gate a reader or exit button at {@code device} works; null if none is near. */
    public static @Nullable SecurityGate nearest(ServerLevel level, BlockPos device) {
        return BlockPos.findClosestMatch(device, REACH, REACH, p -> isGate(level.getBlockState(p))).map(p -> at(level, p)).orElse(null);
    }

    /** A player's use of the gate at {@code pos}, with whatever they hold. */
    static void use(Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel server)) return;
        SecurityGate gate = at(server, pos);
        if (gate != null && allowed(player, USE)) gate.use(player);
    }

    /** What jams it: any part of it jammed holds all of it. */
    public Optional<ResourceLocation> jam() {
        return parts.stream().flatMap(p -> DoorJams.get().by(level, p).stream()).findFirst();
    }

    private void use(Player player) {
        Optional<ResourceLocation> jam = jam();
        if (jam.isPresent()) {
            Jams.tried(level, parts.getFirst(), player, jam.get());
            return;
        }
        AccessLock lock = lock();
        boolean device = level.getBlockState(parts.getFirst()).getBlock() instanceof SecurityDoorBlock door && door.needsDevice()
                || lock.isLocked() && lock.mode() == LockMode.KEYCARD_ONLY;
        boolean reader = device || !readerLocks().isEmpty();
        if (!lock.isLocked() && !reader) {
            if (isOpen()) close();
            else setOpen(true);
            return;
        }
        if (isOpen()) return;
        Optional<Site> site = Sites.at(level, parts.getFirst());
        if (!device && present(player, lock, site)) {
            open(lock.autoCloseSeconds(), player);
            player.displayClientMessage(Component.translatable("apoc_facility.security.unlocked"), true);
        } else {
            // One that wants a card and has no reader is shut from its other side.
            String why = device && lock.isLocked() && readerLocks().isEmpty() ? "bolted" : device || !lock.isLocked() ? "use_reader" : holdsCredential(player) ? "denied" : "locked";
            // In a building with a name, the key has one too.
            boolean named = site.isPresent() && !why.equals("use_reader") && !lock.keyRooms().isEmpty();
            player.displayClientMessage(named
                    ? Component.translatable("apoc_facility.security.wants", SiteKeys.key(site.get(), lock.keyRooms().getFirst()).getHoverName())
                    : Component.translatable("apoc_facility.security." + why), true);
            level.playSound(null, parts.getFirst(), SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
    }

    /** Whether {@code player} may do {@code action} now, by the other mods' rules; if not, they are told why. */
    static boolean allowed(Player player, ResourceLocation action) {
        PlayerActionEvent check = PlayerActionEvent.check(player, action);
        if (check.isCanceled() && check.reason() != null) player.displayClientMessage(check.reason(), true);
        return !check.isCanceled();
    }

    /** Whether a key or keycard in {@code player}'s hands opens {@code lock}, in {@code site}; a key wears by one use. */
    static boolean present(Player player, AccessLock lock, Optional<Site> site) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!lock.matchesStack(stack, site.map(Site::id))) continue;
            boolean own = site.isPresent() && FacilityItems.credentialOf(stack).facilityId().equals(site.map(Site::id));
            if (stack.getItem() instanceof FacilityKeyItem) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            if (own) FacilityMilestones.grant(player, FacilityMilestones.KEY);
            return true;
        }
        return false;
    }

    private static boolean holdsCredential(Player player) {
        return player.isHolding(stack -> stack.getItem() instanceof FacilityKeyItem || stack.getItem() instanceof FacilityKeycardItem);
    }

    /** The lock on it; one that is not locked if no part has any. */
    public AccessLock lock() {
        for (BlockPos part : parts) {
            if (level.getBlockEntity(part) instanceof SecurityLockBlockEntity be && be.lock().isLocked()) return be.lock();
        }
        return AccessLock.unlocked(LockMode.EITHER, 0);
    }

    /** Every lock that opens it: its own, if it is locked, and those of the readers that work it. */
    public List<AccessLock> locks() {
        List<AccessLock> locks = readerLocks();
        if (lock().isLocked()) locks.add(lock());
        return locks;
    }

    /** The locks of the locked readers that work it. */
    private List<AccessLock> readerLocks() {
        List<AccessLock> locks = new ArrayList<>();
        for (BlockPos part : parts) {
            for (BlockPos p : BlockPos.betweenClosed(part.offset(-REACH, -PANELS - REACH, -REACH), part.offset(REACH, REACH + 1, REACH))) {
                if (!(level.getBlockState(p).getBlock() instanceof KeycardReaderBlock)) continue;
                if (!(level.getBlockEntity(p) instanceof SecurityLockBlockEntity be) || !be.lock().isLocked()) continue;
                SecurityGate its = nearest(level, p);
                if (its != null && parts.contains(its.parts.getFirst())) locks.add(be.lock());
            }
        }
        return locks;
    }

    public boolean isOpen() {
        return level.getBlockState(parts.getFirst()).getValue(BlockStateProperties.OPEN);
    }

    /** Opens it, loudly, for {@code by}: for {@code seconds}, or if 0 until the sortie of {@code by} ends. */
    public void open(int seconds, Player by) {
        if (isOpen() || jam().isPresent()) return;
        setOpen(true);
        BlockPos at = parts.getFirst();
        float loudness = isHeavy() ? FacilityConfig.blastDoorNoise() : FacilityConfig.keyDoorNoise();
        if (loudness > 0) NoiseEvent.post(level, Vec3.atCenterOf(at), loudness, NOISE, by);
        if (seconds > 0) level.scheduleTick(at, level.getBlockState(at).getBlock(), seconds * 20);
        else OpenGates.get(level.getServer()).opened(level, at, by);
    }

    /** Shuts it; jammed, as soon as it moves again. */
    public void close() {
        if (jam().isPresent()) {
            for (BlockPos part : parts) OpenGates.get(level.getServer()).closeAsItLoads(GlobalPos.of(level.dimension(), part));
            return;
        }
        setOpen(false);
        for (BlockPos part : parts) OpenGates.get(level.getServer()).closed(level, part);
    }

    /** A shutter or a blast door, worked by pistons. */
    private boolean isHeavy() {
        return !(level.getBlockState(parts.getFirst()).getBlock() instanceof SecurityDoorBlock door) || door.isHeavy();
    }

    private void setOpen(boolean open) {
        if (isHeavy() && isOpen() != open) {
            SoundEvent sound = open ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT;
            level.playSound(null, parts.getFirst(), sound, SoundSource.BLOCKS, 1.0f, 0.9f);
        }
        for (BlockPos part : parts) {
            BlockState state = level.getBlockState(part);
            if (state.getBlock() instanceof SecurityDoorBlock door) {
                door.setOpen(null, level, state, part, open);
            } else {
                for (int i = 0; i <= PANELS; i++) {
                    BlockState panel = level.getBlockState(part.below(i));
                    if (i > 0 && !(panel.getBlock() instanceof SecurityShutterBlock)) break;
                    level.setBlock(part.below(i), panel.setValue(BlockStateProperties.OPEN, open), Block.UPDATE_ALL);
                }
            }
        }
    }
}
