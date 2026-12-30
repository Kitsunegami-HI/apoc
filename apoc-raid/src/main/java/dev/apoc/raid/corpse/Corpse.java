package dev.apoc.raid.corpse;

import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.SearchableEntity;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * A body left lying that is searched for what it holds, whoever it was: a player ({@link CorpseEntity}), a monster
 * ({@link MobCorpse}). It is gone once it is emptied, and after a while with whatever is left. It lies in one of a few
 * poses ({@link CorpsePose}): where it comes to rest it lies as it has room to ({@link CorpseLie}).
 */
public abstract class Corpse extends Entity implements SearchableEntity {
    private static final EntityDataAccessor<Integer> POSE = SynchedEntityData.defineId(Corpse.class, EntityDataSerializers.INT);

    private final SearchState search = new SearchState();
    long diedAt;
    /** It has gone the ordinary way (emptied, its time up): no word of it being lost as it is removed. */
    private boolean ended;
    private final CorpsePart[] parts = new CorpsePart[CorpsePose.MAX_PIECES];
    /** Where it was last laid out; null before it has been. */
    private @Nullable Vec3 laidAt;

    Corpse(EntityType<? extends Corpse> type, Level level) {
        super(type, level);
        for (int i = 0; i < parts.length; i++) parts[i] = new CorpsePart(this);
        // As the dragon does: the parts' ids follow its own, on the client as on the server.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(POSE, CorpsePose.BACK.ordinal());
    }

    public long diedAt() {
        return diedAt;
    }

    /** Active ticks since the death (the world's active time: ticks with someone online, region state's clock). */
    public long age(MinecraftServer server) {
        return Regions.now(server) - diedAt;
    }

    /** Makes it {@code ticks} of active time older: for the GameTests, which do not wait an hour. */
    public void backdate(long ticks) {
        diedAt -= ticks;
    }

    /** How the body lies, facing {@link #getYRot}. */
    public CorpsePose pose() {
        return CorpsePose.values()[entityData.get(POSE)];
    }

    /** The poses it would lie in, the first it has room for. */
    abstract List<CorpsePose> wanted();

    CorpsePose.Shape shape(CorpsePose pose) {
        return pose.shape;
    }

    /** Lays it out on the ground it is on. */
    void lay() {
        CorpseLie lie = CorpseLie.find(level(), position(), getYRot(), wanted(), this::shape);
        entityData.set(POSE, lie.pose().ordinal());
        setPos(lie.at());
        setYRot(lie.yaw());
        laidAt = position();
        placeParts();
        laidOut();
    }

    /** It has just been laid out where it now rests. */
    void laidOut() {}

    private void placeParts() {
        List<CorpsePose.Piece> pieces = shape(pose()).pieces();
        for (int i = 0; i < parts.length; i++) parts[i].place(pieces.get(Math.min(i, pieces.size() - 1)).box(position(), getYRot()));
    }

    @Override
    public SearchState search() {
        return search;
    }

    @Override
    public abstract @Nullable Component searchTitle(ServerPlayer player);

    @Override
    public boolean stillValid(Player player) {
        return isAlive() && player.canInteractWithEntity(this, 4.0);
    }

    @Override
    public void searchChanged() {
        // Entities are saved with their chunk; nothing to mark.
    }

    @Override
    public void closedBy(ServerPlayer by) {
        if (search.isEmpty()) end();
    }

    /** Gone the ordinary way. */
    void end() {
        ended = true;
        discard();
    }

    @Override
    public void tick() {
        super.tick();
        // As a dropped item lies: once still on the ground, looked at again only every fourth tick, so it falls once its
        // ground goes. Many lie about after a fight.
        boolean still = onGround() && getDeltaMovement().lengthSqr() < 1e-4;
        if (!still || (tickCount + getId()) % 4 == 0) {
            if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().multiply(0.5, 0.98, 0.5));
            if (onGround()) setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        }
        // Come to rest somewhere new: fallen there, or washed up, or just read from a save of before corpses had poses.
        if (!level().isClientSide && onGround() && getDeltaMovement().lengthSqr() < 1e-4 && (laidAt == null || laidAt.distanceToSqr(position()) > 0.01)) lay();
        placeParts();
        if (level() instanceof ServerLevel server && tickCount % 20 == 0 && timeUp(server)) expire();
    }

    /** Whether it has lain there long enough; asked once a second. */
    abstract boolean timeUp(ServerLevel level);

    /** Its time is up: gone, with what was left on it. */
    void expire() {
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        lost(server);
        end();
    }

    /** It goes with what was left on it. */
    void lost(ServerLevel level) {}

    /**
     * Destroyed some other way (the void, {@code /kill}) with things still on it: they are gone as if its time had been
     * up. Unloading with its chunk is not that.
     */
    @Override
    public void remove(RemovalReason reason) {
        if (!ended && reason.shouldDestroy() && level() instanceof ServerLevel server && !search.isEmpty()) {
            ended = true;
            lost(server);
        }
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

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /** The whole body, which is longer than its own box. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double far = 64 * getViewScale();
        return distance < far * far;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        diedAt = tag.getLong("died_at");
        CorpsePose pose = CorpsePose.CODEC.byName(tag.getString("pose"));
        if (pose != null) {
            entityData.set(POSE, pose.ordinal());
            laidAt = position();
        }
        if (tag.contains("search")) search.load(tag.getCompound("search"), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("died_at", diedAt);
        if (laidAt != null) tag.putString("pose", pose().getSerializedName());
        CompoundTag items = new CompoundTag();
        search.save(items, registryAccess());
        tag.put("search", items);
    }
}
