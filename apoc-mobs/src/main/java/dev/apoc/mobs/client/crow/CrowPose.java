package dev.apoc.mobs.client.crow;

/**
 * How a crow holds itself at one moment: all that {@link CrowModel#pose} needs, so the birds of a flock, which are no
 * entities, take the same model. {@link CrowActs} makes these out of the time.
 *
 * @param walk      phase of its steps on the ground, in radians: at every multiple of pi the feet are together, so it
 *                  comes to a stand there; 0 stands. Below 0 it hops instead, both feet at once, a hop every 2 pi
 * @param headYaw   where the bill points, in degrees relative to the body; positive is to its right
 * @param headPitch the same up and down, from the horizontal, whatever the body does; positive is down
 * @param headTilt  the sideways tilt with which it looks at something with one eye, in degrees; positive brings the
 *                  right ear down
 * @param wing      phase of the wing beat in radians: highest at pi / 2, lowest at 3 pi / 2
 * @param fold      1 with the wings folded, 0 spread
 * @param glide     1 with the wings held in a shallow V, 0 beating
 * @param tail      spread of the tail, 0 to 1; in the air more than .6 of it brakes: the body rears, the feet reach out
 * @param beak      open, 0 to 1
 * @param crouch    0 to 1, before it takes off or as it caws: it bows and stretches forward, the tail dips
 * @param puff      feathers fluffed, 0 to 1
 * @param breath    phase of its breathing, in radians
 */
public record CrowPose(float walk, float headYaw, float headPitch, float headTilt, float wing, float fold, float glide,
                       float tail, float beak, float crouch, float puff, float breath) {
    /** Standing, wings folded, looking ahead. */
    public static final CrowPose STANDING = new CrowPose(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0);

    public CrowPose withWalk(float walk) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withHead(float yaw, float pitch, float tilt) {
        return new CrowPose(walk, yaw, pitch, tilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withWings(float wing, float fold, float glide) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withTail(float tail) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withBeak(float beak) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withCrouch(float crouch) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withPuff(float puff) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }

    public CrowPose withBreath(float breath) {
        return new CrowPose(walk, headYaw, headPitch, headTilt, wing, fold, glide, tail, beak, crouch, puff, breath);
    }
}
