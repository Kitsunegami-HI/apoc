package dev.apoc.raid.supply;

import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.SearchableEntity;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A crate of supplies: it comes down out of the sky, stands where it lands, and is searched. What becomes of it is its
 * {@link Drop}'s business ({@link Supplies}); one whose drop is over is gone.
 */
public class SupplyCrate extends Entity implements SearchableEntity {
    /** Whose it is, and so how it looks and comes down. */
    public enum Kind implements StringRepresentable {
        /** Survivors' supplies: a wooden crate under a parachute. */
        SURVIVORS("survivors");

        public static final StringRepresentable.EnumCodec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum State { FALLING, SHUT, OPEN }

    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(SupplyCrate.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(SupplyCrate.class, EntityDataSerializers.INT);
    /** How fast it comes down, in blocks a tick. */
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(SupplyCrate.class, EntityDataSerializers.FLOAT);
    /** How long after landing the parachute sinks, as the client sees it. */
    public static final int SETTLE_TICKS = 40;
    /** How long its lid takes to open. */
    private static final int OPEN_TICKS = 8;
    /** How deep it lies in water, and how fast it comes up to that from under it, in blocks a tick. */
    private static final double DRAUGHT = 0.35, RISE = 0.1;

    private final SearchState search = new SearchState();
    private int drop;
    private ResourceLocation theme = ResourceLocation.withDefaultNamespace("empty");
    /** On the client: the tick it was first seen on the ground after being seen falling; negative if it never was. */
    private int settledAt = -1;
    /** The same for its lid, seen to open. */
    private int openedAt = -1;
    private State was = State.OPEN;

    public SupplyCrate(EntityType<? extends SupplyCrate> type, Level level) {
        super(type, level);
    }

    /** One for {@code drop}, holding {@code contents} in {@code rows} rows, each somewhere in them; in the air unless put down. */
    static SupplyCrate of(ServerLevel level, Drop drop, List<ItemStack> contents, int rows, float searchTime, double blocksASecond, RandomSource random) {
        SupplyCrate crate = new SupplyCrate(Supplies.CRATE.get(), level);
        crate.drop = drop.id();
        crate.theme = drop.theme();
        crate.entityData.set(KIND, drop.kind().ordinal());
        crate.entityData.set(SPEED, (float) (blocksASecond / 20));
        crate.setYRot(random.nextInt(4) * 90 + random.nextFloat() * 30 - 15);
        List<ItemStack> slots = new ArrayList<>(contents);
        int size = Math.clamp(rows * 9L, 9, SearchState.MAX_SLOTS);
        while (slots.size() < size) slots.add(ItemStack.EMPTY);
        Util.shuffle(slots, random);
        crate.search.fill(slots.subList(0, size), searchTime);
        return crate;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, 0);
        builder.define(STATE, State.FALLING.ordinal());
        builder.define(SPEED, 0.3f);
    }

    public Kind kind() {
        return Kind.values()[Math.clamp(entityData.get(KIND), 0, Kind.values().length - 1)];
    }

    public State state() {
        return State.values()[Math.clamp(entityData.get(STATE), 0, State.values().length - 1)];
    }

    void setState(State state) {
        entityData.set(STATE, state.ordinal());
    }

    /** Its {@link Drop}'s number. */
    public int drop() {
        return drop;
    }

    public ResourceLocation theme() {
        return theme;
    }

    @Override
    public SearchState search() {
        return search;
    }

    /** Anyone may, once it is down. */
    @Override
    public @Nullable Component searchTitle(ServerPlayer player) {
        return state() == State.FALLING ? null : Component.translatable("apoc_raid.supply.crate." + kind().getSerializedName(), SupplyTheme.name(theme));
    }

    @Override
    public boolean stillValid(Player player) {
        return isAlive() && player.canInteractWithEntity(this, 4.0);
    }

    @Override
    public void searchChanged() {
        // Entities are saved with their chunk; nothing to mark.
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (state() == State.FALLING || player.isSpectator()) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        Supplies.open(this);
        SearchMenu.open(serverPlayer, this, searchTitle(serverPlayer));
        return InteractionResult.CONSUME;
    }

    /** How far its parachute has sunk since it landed, 0 to 1, for whoever saw it come down; 1 for all others. */
    public float settled(float partialTick) {
        if (state() == State.FALLING) return 0;
        return settledAt < 0 ? 1 : Math.min(1, (tickCount + partialTick - settledAt) / SETTLE_TICKS);
    }

    /** How far its lid is open, 0 to 1. */
    public float opened(float partialTick) {
        if (state() != State.OPEN) return 0;
        return openedAt < 0 ? 1 : Math.min(1, (tickCount + partialTick - openedAt) / OPEN_TICKS);
    }

    @Override
    public void tick() {
        super.tick();
        boolean falling = state() == State.FALLING;
        if (level() instanceof ServerLevel level) {
            if (tickCount % 20 == 1 && !Supplies.knows(level, this)) {
                discard();
                return;
            }
        } else {
            if (tickCount > 1 && was == State.FALLING && !falling) settledAt = tickCount;
            if (tickCount > 1 && was == State.SHUT && state() == State.OPEN) openedAt = tickCount;
            was = state();
        }
        if (falling) {
            // At a steady pace, on the client too: it is told where the crate is only now and then.
            setDeltaMovement(0, -entityData.get(SPEED), 0);
            move(MoverType.SELF, getDeltaMovement());
            boolean down = floats(Double.MAX_VALUE) || onGround() || getY() <= level().getMinBuildHeight();
            if (down && level() instanceof ServerLevel level) land(level);
        } else if (!floats(RISE) && (!onGround() || (tickCount + getId()) % 4 == 0)) {
            // Its ground dug away, it falls on.
            setDeltaMovement(0, onGround() ? -0.04 : getDeltaMovement().y * 0.98 - 0.04, 0);
            move(MoverType.SELF, getDeltaMovement());
        }
    }

    /** Whether it is borne by the water (or lava) its foot is in: then it comes up to float there, by {@code most} at once. */
    private boolean floats(double most) {
        double line = waterline() - DRAUGHT;
        // A hair over it is still on it: the client is told where it is less exactly.
        if (getY() > line + 0.01) return false;
        setPos(getX(), Math.min(line, getY() + most), getZ());
        setDeltaMovement(Vec3.ZERO);
        return true;
    }

    /** How high what its foot is in reaches there, if that is a fluid; else lower than anything. */
    private double waterline() {
        BlockPos at = blockPosition();
        FluidState fluid = level().getFluidState(at);
        if (fluid.isEmpty()) return Double.NEGATIVE_INFINITY;
        for (FluidState over = level().getFluidState(at.above()); !over.isEmpty(); over = level().getFluidState(at.above())) {
            at = at.above();
            fluid = over;
        }
        return at.getY() + fluid.getHeight(level(), at);
    }

    void land(ServerLevel level) {
        setState(State.SHUT);
        setDeltaMovement(0, 0, 0);
        Supplies.landed(level, this);
    }

    /** Taken away by hand ({@code /kill}) or fallen out of the world, its drop is over. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel level) Supplies.lost(level, this);
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    /** One stands on it, and does not walk through it; coming down it pushes nobody into the ground. */
    @Override
    public boolean canBeCollidedWith() {
        return state() != State.FALLING;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /** With its parachute. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return state() == State.FALLING || settled(0) < 1 ? getBoundingBox().inflate(4, 0, 4).expandTowards(0, 10, 0) : getBoundingBox().inflate(2, 0.5, 2);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double far = (state() == State.FALLING ? 512 : 128) * getViewScale();
        return distance < far * far;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        drop = tag.getInt("drop");
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("theme"));
        if (id != null) theme = id;
        Kind kind = Kind.CODEC.byName(tag.getString("kind"));
        if (kind != null) entityData.set(KIND, kind.ordinal());
        entityData.set(STATE, Math.clamp(tag.getInt("state"), 0, State.values().length - 1));
        entityData.set(SPEED, tag.getFloat("speed"));
        if (tag.contains("search")) search.load(tag.getCompound("search"), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("drop", drop);
        tag.putString("theme", theme.toString());
        tag.putString("kind", kind().getSerializedName());
        tag.putInt("state", state().ordinal());
        tag.putFloat("speed", entityData.get(SPEED));
        CompoundTag items = new CompoundTag();
        search.save(items, registryAccess());
        tag.put("search", items);
    }
}
