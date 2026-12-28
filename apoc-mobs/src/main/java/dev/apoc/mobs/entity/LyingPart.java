package dev.apoc.mobs.entity;

import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import java.util.List;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A piece of the body of an infected that lies ({@link Infected#isLying}), for what is aimed at it to strike: its own box
 * is no longer than it is wide, round the neck, for it has to get through a one-block gap, and the game's boxes cannot lie
 * askew. A blow or a round that meets the piece strikes that part of the body; nothing else finds it there. They are among
 * the level's entities only while it lies: every search for entities goes through all the parts there are.
 */
public final class LyingPart extends InfectedPiece<Infected> {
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
    /** Of a finned, whose left foot ends in a flipper. */
    private static final List<Piece> WITH_FLIPPER = Stream.concat(PIECES.stream(), Stream.of(
            new Piece(Limb.LEFT_LEG, -0.13, -1.7, 0.4, 0.35, null), new Piece(Limb.LEFT_LEG, -0.13, -2.07, 0.4, 0.35, null))).toList();

    private final Piece piece;

    LyingPart(Infected of, Piece piece) {
        super(of);
        this.piece = piece;
    }

    /** Those of an {@code archetype}. */
    static List<Piece> pieces(Archetype archetype) {
        return archetype == Archetype.FINNED ? WITH_FLIPPER : PIECES;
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
        if (of.bodyPitch() != 0) {
            // Askew in the water: the middle of it goes round the neck.
            double up = piece.height / 2;
            at = of.position().add(HitLocator.askew(of, from.add(0, up, 0)).subtract(0, up, 0).scale(scale));
        }
        double half = piece.width * scale / 2;
        setPos(at);
        setOldPosAndRot();
        if (gone()) setBoundingBox(new AABB(at, at)); // nothing there, nor drawn there with the hitboxes shown
        else setBoundingBox(new AABB(at.x - half, at.y, at.z - half, at.x + half, at.y + piece.height * scale, at.z + half));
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
}
