package dev.apoc.mobs.entity;

import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.mixin.ClientLevelParts;
import dev.apoc.mobs.mixin.ServerLevelParts;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * A piece of the body of an infected that lies ({@link Infected#isLying}), for what is aimed at it to strike: its own box
 * is no longer than it is wide, round the neck, for it has to get through a one-block gap, and the game's boxes cannot lie
 * askew. A blow or a round that meets the piece strikes that part of the body; nothing else finds it there. They are among
 * the level's entities only while it lies: every search for entities goes through all the parts there are.
 */
public final class LyingPart extends PartEntity<Infected> {
    /**
     * Where a piece is, seen from the neck (blocks, on a body of size 1): to the body's right, and ahead of the neck, as
     * {@code InfectedRenderer} and the animations lay it; and its box, so wide both ways and so high from the ground.
     *
     * @param limb  what of the body it is; null for the trunk
     * @param still where it is instead, playing dead ({@link Infected#LYING}); null for the same place
     */
    record Piece(@Nullable Limb limb, double right, double ahead, double width, double height, @Nullable Vec3 still) {}

    /** The trunk, higher for what grows out of some backs; the legs in two pieces each; the arms, reaching ahead (but one, playing dead). */
    static final List<Piece> PIECES = List.of(
            new Piece(null, 0, -0.45, 0.55, 0.5, null),
            new Piece(Limb.RIGHT_LEG, 0.13, -0.93, 0.4, 0.35, null), new Piece(Limb.RIGHT_LEG, 0.13, -1.32, 0.4, 0.35, null),
            new Piece(Limb.LEFT_LEG, -0.13, -0.93, 0.4, 0.35, null), new Piece(Limb.LEFT_LEG, -0.13, -1.32, 0.4, 0.35, null),
            new Piece(Limb.RIGHT_ARM, 0.38, 0.38, 0.4, 0.35, null), new Piece(Limb.LEFT_ARM, -0.38, 0.38, 0.4, 0.35, new Vec3(-0.4, 0, -0.4)));

    private final Piece piece;

    LyingPart(Infected of, Piece piece) {
        super(of);
        this.piece = piece;
        refreshDimensions();
    }

    /** No eyes in it, but well over it: TaCZ takes a round that strikes anything within a quarter block of its eyes for one in the head. */
    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.fixed(0, 0).withEyeHeight(3);
    }

    /** How many there are of one that lies. */
    public static int pieces() {
        return PIECES.size();
    }

    /** What of the body it is; null for the trunk. */
    public @Nullable Limb limb() {
        return piece.limb;
    }

    /** Puts it where that part of the body is now. */
    void follow() {
        Infected of = getParent();
        double scale = of.getAgeScale() * of.getScale();
        Vec3 from = piece.still != null && of.dormancy() == Infected.LYING ? piece.still : new Vec3(piece.right, 0, piece.ahead);
        Vec3 at = of.position().add(HitLocator.alongBody(of.yBodyRot, from).scale(scale));
        double half = piece.width * scale / 2;
        setPos(at);
        setOldPosAndRot();
        if (gone()) setBoundingBox(new AABB(at, at)); // nothing there, nor drawn there with the hitboxes shown
        else setBoundingBox(new AABB(at.x - half, at.y, at.z - half, at.x + half, at.y + piece.height * scale, at.z + half));
    }

    /** Whether {@code level} finds {@code parts} among its entities from now on. Either side. */
    static void find(Level level, LyingPart[] parts, boolean found) {
        Int2ObjectMap<PartEntity<?>> all = level instanceof ServerLevelParts server ? server.apoc_mobs$parts() : level instanceof ClientLevelParts client ? client.apoc_mobs$parts() : null;
        if (all == null) return;
        for (LyingPart part : parts) {
            if (found) all.put(part.getId(), part);
            else all.remove(part.getId(), part);
        }
    }

    /** What came off is not there to strike. */
    @Override
    public boolean isPickable() {
        Infected of = getParent();
        return of.isPickable() && of.isAlive() && !gone();
    }

    /** Whether the limb it is a piece of has come off. */
    private boolean gone() {
        return piece.limb != null && getParent().limb(piece.limb).gone();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().struckOn(this, source, amount);
    }

    /** A blast finds the body once, not once for each piece of it. */
    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    /** Looked for by what kind it is (a selector, a data pack's search), the infected is found, not the pieces of it. */
    @Override
    public EntityType<?> getType() {
        return EntityType.MARKER;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean is(Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
