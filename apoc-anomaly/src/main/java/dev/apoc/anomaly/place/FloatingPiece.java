package dev.apoc.anomaly.place;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A piece of a building that hangs in the air and turns, slowly: some blocks, drawn and nothing else. It cannot be stood
 * on, hit or broken, and does nothing a tick. A structure brings it as an entity of its template, and it goes with that:
 *
 * <pre>{id: "apoc_anomaly:floating_piece", Piece: {blocks: [{pos: [I; 0, 0, 0], state: {Name: "minecraft:bricks"}}], turn: 4.0f, bob: 0.2f}}</pre>
 */
public final class FloatingPiece extends Entity {
    /** As many blocks as one may have: one that is larger is better several. */
    public static final int MOST = 128;

    /** @param pos where it is among the others; the middle of all of them is where the entity is */
    public record Cell(BlockPos pos, BlockState state) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Cell::pos),
                BlockState.CODEC.fieldOf("state").forGetter(Cell::state)
        ).apply(i, Cell::new));
    }

    /**
     * @param turn   how fast it turns about its upright axis, in degrees a second; less than 0 the other way
     * @param lean   how far that axis leans, in degrees, about x and about z
     * @param bob    how far it goes up and down, in blocks
     * @param period how long it takes for that, in seconds
     */
    public record Piece(List<Cell> blocks, float turn, List<Float> lean, float bob, float period) {
        public static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
                Cell.CODEC.listOf(1, MOST).fieldOf("blocks").forGetter(Piece::blocks),
                Codec.floatRange(-360, 360).optionalFieldOf("turn", 0f).forGetter(Piece::turn),
                Codec.floatRange(-180, 180).listOf(2, 2).optionalFieldOf("lean", List.of(0f, 0f)).forGetter(Piece::lean),
                Codec.floatRange(0, 4).optionalFieldOf("bob", 0f).forGetter(Piece::bob),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("period", 7f).forGetter(Piece::period)
        ).apply(i, Piece::new));

        /** The least and the most corner of all its blocks. */
        AABB box() {
            Vec3i low = blocks.getFirst().pos(), high = low;
            for (Cell c : blocks) {
                low = new Vec3i(Math.min(low.getX(), c.pos().getX()), Math.min(low.getY(), c.pos().getY()), Math.min(low.getZ(), c.pos().getZ()));
                high = new Vec3i(Math.max(high.getX(), c.pos().getX()), Math.max(high.getY(), c.pos().getY()), Math.max(high.getZ(), c.pos().getZ()));
            }
            return new AABB(low.getX(), low.getY(), low.getZ(), high.getX() + 1, high.getY() + 1, high.getZ() + 1);
        }
    }

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocAnomaly.MODID);
    public static final Supplier<EntityType<FloatingPiece>> TYPE = ENTITIES.register("floating_piece",
            () -> EntityType.Builder.<FloatingPiece>of(FloatingPiece::new, MobCategory.MISC).sized(0.5f, 0.5f).fireImmune().clientTrackingRange(10).updateInterval(1200).build("floating_piece"));

    private static final EntityDataAccessor<CompoundTag> PIECE = SynchedEntityData.defineId(FloatingPiece.class, EntityDataSerializers.COMPOUND_TAG);

    private Optional<Piece> piece = Optional.empty();
    private double reach = 1;

    public FloatingPiece(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }

    /** What it is of; empty for one whose data is wrong. */
    public Optional<Piece> piece() {
        return piece;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PIECE, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> changed) {
        super.onSyncedDataUpdated(changed);
        if (!PIECE.equals(changed)) return;
        piece = Piece.CODEC.parse(level().registryAccess().createSerializationContext(NbtOps.INSTANCE), entityData.get(PIECE)).result();
        piece.ifPresent(p -> {
            AABB box = p.box();
            reach = Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize()) / 2 + p.bob();
        });
    }

    @Override
    public void tick() {}

    @Override
    public AABB getBoundingBoxForCulling() {
        return AABB.ofSize(position(), reach * 2, reach * 2, reach * 2);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160 * 160;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Piece", entityData.get(PIECE));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(PIECE, tag.getCompound("Piece"));
    }
}
