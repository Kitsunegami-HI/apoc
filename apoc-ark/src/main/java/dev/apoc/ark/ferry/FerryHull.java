package dev.apoc.ark.ferry;

import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One of the pieces of a ferry: floor, steps, walls, roof, shut doors, which are solid; its benches and the panel at its
 * helm, which are used. Nothing to see; what people walk on and into and use while the ferry stands on its pad
 * ({@link Ferry#stands}), and nothing at all while it flies. The pieces follow the model ({@code FerryModel}), but for the
 * door's lintel (too low to walk under), which is no piece. None is shot.
 *
 * <p>To players they are solid only on clients, which move their own. A server that held players to them would put back
 * everyone whose client has not got the ferry yet, or not any more. What the server moves itself (mobs, what is
 * dropped) it holds to them ({@link #holds}), and mobs find their way about them ({@link FerryWays}).
 *
 * <p>A bench seats whoever uses it, until they crouch ({@link FerrySeat}); the panel opens the ferry's own screen
 * ({@link FerryDesks#openAboard}). Both only for those in the cabin.
 *
 * <p>They are entities of their own, not NeoForge's {@code PartEntity}: Lithium, which the pack has on its servers,
 * looks for things to bump into among the entities of the level's sections, and parts are not in them. For the same
 * reason no piece reaches more than two blocks from its middle: sections further off are not looked in.
 */
public final class FerryHull extends Entity {
    private static final EntityDataAccessor<Integer> FERRY = SynchedEntityData.defineId(FerryHull.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PIECE = SynchedEntityData.defineId(FerryHull.class, EntityDataSerializers.INT);

    /** What a piece is; a jamb is solid to players alone ({@link #holds}). */
    private enum What {
        FLOOR, WALL, JAMB, DOOR, BENCH, PANEL;

        boolean solid() {
            return ordinal() <= DOOR.ordinal();
        }
    }

    /** A box, in the model's pixels (16 a block): x to the ferry's left, y up from the pad, z to its stern. */
    private record Box(double x0, double x1, double y0, double y1, double z0, double z1) {
        Vec3 size() {
            return new Vec3(x1 - x0, y1 - y0, z1 - z0).scale(1 / 16.0);
        }

        AABB on(Vec3 pad, Direction facing) {
            return new AABB(corner(pad, facing, x0, y0, z0), corner(pad, facing, x1, y1, z1));
        }

        private static Vec3 corner(Vec3 pad, Direction facing, double x, double y, double z) {
            Vec3 left = Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()), stern = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
            return pad.add(left.scale(x / 16)).add(0, y / 16, 0).add(stern.scale(z / 16));
        }
    }

    private record Piece(What what, Box box) {
        Piece(What what, double x0, double x1, double y0, double y1, double z0, double z1) {
            this(what, new Box(x0, x1, y0, y1, z0, z1));
        }

        AABB on(Ferry ferry) {
            return box.on(ferry.position(), ferry.getDirection());
        }
    }

    /** How high the floor is, in pixels. */
    private static final int FLOOR = 16;
    private static final List<Piece> PIECES = List.of(
            // The floor, in two halves.
            new Piece(What.FLOOR, -22, 22, 0, FLOOR, -50, -11), new Piece(What.FLOOR, -24, 24, 0, FLOOR, -11, 31),
            // The stern ramp, in steps; and one below each side door.
            new Piece(What.WALL, -10, 10, 0, 12, 31, 40), new Piece(What.WALL, -10, 10, 0, 8, 40, 49), new Piece(What.WALL, -10, 10, 0, 4, 49, 58),
            new Piece(What.WALL, 24, 33, 0, 8, -29, -13), new Piece(What.WALL, -33, -24, 0, 8, -29, -13),
            // The walls: the nose, each side before its door and after it, the tail's, the bulkhead behind the pilots.
            new Piece(What.WALL, -22, 22, FLOOR, 52, -52, -50),
            new Piece(What.WALL, 22, 24, FLOOR, 52, -50, -31), new Piece(What.WALL, -24, -22, FLOOR, 52, -50, -31),
            new Piece(What.JAMB, 23, 25, FLOOR, 52, -11, -8), new Piece(What.JAMB, -25, -23, FLOOR, 52, -11, -8),
            new Piece(What.WALL, 23, 25, FLOOR, 52, -8, 31), new Piece(What.WALL, -25, -23, FLOOR, 52, -8, 31),
            new Piece(What.WALL, 21, 24, 18, 46, 31, 47), new Piece(What.WALL, -24, -21, 18, 46, 31, 47),
            new Piece(What.WALL, 8, 22, FLOOR, 52, -36, -34), new Piece(What.WALL, -22, -8, FLOOR, 52, -36, -34),
            // The roof, in two halves.
            new Piece(What.WALL, -24, 24, 52, 54, -50, -2), new Piece(What.WALL, -24, 24, 52, 54, -2, 46),
            // The doors, shut: at the sides, and the ramp.
            new Piece(What.DOOR, 23, 25, FLOOR, 52, -31, -11), new Piece(What.DOOR, -25, -23, FLOOR, 52, -31, -11), new Piece(What.DOOR, -21, 21, FLOOR, 46, 31, 33),
            // The benches, a piece for each who sits there, in the order of their places ({@link FerrySeat}).
            bench(true, 10), bench(true, 22), bench(true, -2), bench(false, 10), bench(false, 22), bench(false, -2),
            // The panel in the middle of the helm.
            new Piece(What.PANEL, -7, 7, 22, 36, -53, -45));
    /** How many pieces a ferry has. */
    public static final int COUNT = PIECES.size();
    /** The first of the benches, by its number among the pieces. */
    private static final int BENCH = COUNT - 1 - FerrySeat.BENCHES;

    /** A place on the bench to the ferry's left or right, {@code z} its middle. */
    private static Piece bench(boolean left, double z) {
        return left ? new Piece(What.BENCH, 13, 23, FLOOR, 32, z - 6, z + 6) : new Piece(What.BENCH, -23, -13, FLOOR, 32, z - 6, z + 6);
    }

    /** Where people stand inside, in blocks from the middle of the pad: to the left, and to the stern. */
    private static final int[][] SEATS = {{0, 0}, {0, 1}, {0, -1}, {1, -1}, {-1, -1}, {0, -2}};
    /** The cabin, the pilots' part too: where one's feet are in it, standing on its floor or thereabouts. Its steps are not. */
    private static final Box CABIN = new Box(-23, 23, FLOOR - 8, 52, -50, 31);
    /** How many blocks to the side of the pad's middle the ferry's hull, legs and steps are past. */
    private static final int BESIDE = 3;

    private static boolean solidHere;

    public FerryHull(EntityType<? extends FerryHull> type, Level level) {
        super(type, level);
        noPhysics = true;
        setInvulnerable(true);
    }

    /**
     * Sees that {@code ferry} has its pieces round it, {@code hull}: each is put where it belongs if it is missing (it
     * goes with the chunk it is in, which may not be the ferry's) and that place is loaded.
     */
    static void keep(Ferry ferry, FerryHull[] hull) {
        for (int i = 0; i < COUNT; i++) {
            if (hull[i] != null && !hull[i].isRemoved()) continue;
            Vec3 at = PIECES.get(i).on(ferry).getBottomCenter();
            if (!ferry.level().isLoaded(BlockPos.containing(at))) continue;
            FerryHull piece = hull[i] = new FerryHull(Ferries.HULL.get(), ferry.level());
            piece.entityData.set(FERRY, ferry.getId());
            piece.entityData.set(PIECE, i);
            piece.moveTo(at.x, at.y, at.z, ferry.getYRot(), 0);
            ferry.level().addFreshEntity(piece);
        }
    }

    /** The room the pieces of {@code ferry}'s floor take up, down to the pad. */
    static List<AABB> floors(Ferry ferry) {
        return PIECES.stream().filter(p -> p.what() == What.FLOOR).map(p -> p.on(ferry)).toList();
    }

    /** Where people stand inside a ferry facing {@code facing} on the pad over {@code beacon}, the middle first. */
    static List<BlockPos> seats(BlockPos beacon, Direction facing) {
        return Arrays.stream(SEATS).map(s -> beacon.above(1 + FLOOR / 16).relative(facing.getCounterClockWise(), s[0]).relative(facing.getOpposite(), s[1])).toList();
    }

    /** Whether {@code at}, where someone's feet are, is in the cabin of a ferry facing {@code facing} on the pad over {@code beacon}. */
    static boolean inside(Vec3 at, BlockPos beacon, Direction facing) {
        return CABIN.on(Vec3.atBottomCenterOf(beacon.above()), facing).contains(at);
    }

    /** Whether the column of {@code pos} is beside a ferry facing {@code facing} on the pad over {@code beacon}, clear of it. */
    static boolean beside(BlockPos pos, BlockPos beacon, Direction facing) {
        return Math.abs(facing.getAxis() == Direction.Axis.Z ? pos.getX() - beacon.getX() : pos.getZ() - beacon.getZ()) >= BESIDE;
    }

    /** Whether {@code entity} stands on a ferry, or just over one, as its client has it. */
    public static boolean under(Entity entity) {
        return !entity.level().getEntities(Ferries.HULL.get(), entity.getBoundingBox().inflate(0.0625).expandTowards(0, -0.55, 0), FerryHull::stands).isEmpty();
    }

    /** For the GameTests, which have no client: {@code walk} as a client would have it, the pieces solid. */
    public static void asOnAClient(Runnable walk) {
        solidHere = true;
        try {
            walk.run();
        } finally {
            solidHere = false;
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FERRY, 0).define(PIECE, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (data.equals(PIECE)) setBoundingBox(makeBoundingBox());
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        // That puts it in its place before it turns it round.
        setBoundingBox(makeBoundingBox());
    }

    @Override
    protected AABB makeBoundingBox() {
        Vec3 size = PIECES.get(entityData.get(PIECE)).box().size();
        boolean along = getDirection().getAxis() == Direction.Axis.Z;
        return AABB.ofSize(position().add(0, size.y / 2, 0), along ? size.x : size.z, size.y, along ? size.z : size.x);
    }

    /** Whether it is a piece of {@code ferry}'s. */
    public boolean partOf(Ferry ferry) {
        return entityData.get(FERRY) == ferry.getId();
    }

    private What what() {
        return PIECES.get(entityData.get(PIECE)).what();
    }

    private @Nullable Ferry ferry() {
        return level().getEntity(entityData.get(FERRY)) instanceof Ferry ferry ? ferry : null;
    }

    /** Whether it is solid, to whomever it is solid to. */
    private boolean stands() {
        What what = what();
        return what.solid() && ferry() instanceof Ferry ferry && ferry.stands() && (what != What.DOOR || ferry.shut());
    }

    @Override
    public boolean canBeCollidedWith() {
        return (level().isClientSide() || solidHere) && stands();
    }

    /**
     * On the server: whether {@code entity} is held to it, as one the server moves itself. Not a player, nor what a player
     * steers. Not to a jamb: mobs go by whole blocks, and the row of blocks through a side door runs so near the one
     * after it that they would catch on it.
     */
    public boolean holds(Entity entity) {
        return !level().isClientSide() && movesItself(entity) && what() != What.JAMB && stands();
    }

    /** Whether the server moves {@code entity}, not the client of a player. */
    static boolean movesItself(Entity entity) {
        return !(entity instanceof Player) && !(entity.getControllingPassenger() instanceof Player);
    }

    // ---- The benches and the panel.

    /** Only to be aimed at, which clients do: by those in the cabin, and a bench only while nobody sits there. */
    @Override
    public boolean isPickable() {
        What what = what();
        if (what.solid() || !level().isClientSide() || !(ferry() instanceof Ferry ferry) || !ferry.stands()) return false;
        return level().players().stream().anyMatch(p -> p.isLocalPlayer() && ferry.inside(p)) && (what != What.BENCH || FerrySeat.free(ferry, bench()));
    }

    /** Which place on the benches it is ({@link FerrySeat}), if it is one. */
    private int bench() {
        return entityData.get(PIECE) - BENCH;
    }

    /** What using it does, to show over it; null for a piece that is not used. */
    public @Nullable Component use() {
        return switch (what()) {
            case BENCH -> Component.translatable("apoc_ark.ferry.bench");
            case PANEL -> Component.translatable("apoc_ark.ferry.panel");
            default -> null;
        };
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (what().solid() || hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer passenger)) return InteractionResult.SUCCESS;
        if (!(ferry() instanceof Ferry ferry) || !ferry.stands() || !ferry.inside(player)) return InteractionResult.PASS;
        if (what() == What.PANEL) FerryDesks.openAboard(passenger, ferry);
        else if (!FerrySeat.sit(ferry, passenger, bench())) return InteractionResult.PASS;
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    /** It goes when its ferry goes. */
    @Override
    public void tick() {
        if (!level().isClientSide() && !(level().getEntity(entityData.get(FERRY)) instanceof Ferry)) discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }
}
