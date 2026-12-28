package dev.apoc.mobs.client;

import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;

/**
 * What moves of the growths of those of the water ({@link Growth}, by its parts' names): {@code hair}, which stands up and
 * sways under water and hangs out of it; {@code water}, which runs from the mouth, and is not to be seen in the water; and of
 * a finned the {@code flipper}, which lies in line with its leg, and the hose ({@code hose_1} to {@code hose_3}), which
 * trails.
 */
final class WaterGrowth {
    /** How far the flipper is turned back at the ankle. */
    private static final float FLIPPER = 80 * Mth.DEG_TO_RAD;
    /** How long a lock hangs out over the edge of the head from its middle, and how far down that starts, in pixels. */
    private static final float OVER = 4.6F, DOWN = 1.2F;
    /** By how much each piece of the hose has to turn to be in line with the back. */
    private static final float[] IN_LINE = {-0.38F, 0.22F, -0.4F};

    private final @Nullable ModelPart hair, water, flipper;
    /** The upper halves of the locks, each by itself, and how they stand. */
    private final List<ModelPart> locks = new ArrayList<>();
    private final List<ModelPart> hose = new ArrayList<>();

    private WaterGrowth(@Nullable ModelPart hair, @Nullable ModelPart water, @Nullable ModelPart flipper, @Nullable ModelPart hose) {
        this.hair = hair;
        this.water = water;
        this.flipper = flipper;
        if (hair != null) for (int i = 1; i <= 40; i++) if (hair.hasChild("p" + i)) locks.add(hair.getChild("p" + i));
        for (int i = 2; hose != null; i++) {
            this.hose.add(hose);
            hose = child(hose, "hose_" + i);
        }
    }

    static @Nullable WaterGrowth of(Growth growth) {
        ModelPart hair = child(growth.head, "hair"), water = child(growth.head, "water"), flipper = child(growth.leftLeg, "flipper"), hose = child(growth.body, "hose_1");
        return hair == null && water == null && flipper == null && hose == null ? null : new WaterGrowth(hair, water, flipper, hose);
    }

    private static @Nullable ModelPart child(ModelPart of, String name) {
        return of.hasChild(name) ? of.getChild(name) : null;
    }

    void move(WaterInfected entity, float ageInTicks, float partialTick) {
        float age = ageInTicks + entity.getId() * 37;
        if (water != null) water.visible = !entity.headUnder();
        if (hair != null) hair(entity.hairDown(partialTick), age);
        if (flipper != null) flipper.xRot = FLIPPER + Mth.sin(age * 0.35F) * 0.12F * entity.walkAnimation.speed(partialTick);
        if (!hose.isEmpty()) hose(entity, age, partialTick);
    }

    /** Of a head that has come off: no water runs from it, and its hair hangs. */
    void fallen() {
        if (water != null) water.visible = false;
        if (hair != null) hair(1, 0);
    }

    /** {@code down} of the way from standing up to hanging. */
    private void hair(float down, float age) {
        hair.resetPose();
        hair.xRot += Mth.sin(age * 0.06F) * 0.12F * (1 - down);
        hair.zRot += Mth.cos(age * 0.045F) * 0.16F * (1 - down);
        // Wet, it lies close to the head.
        hair.yScale = 1 - 0.6F * down;
        hair.xScale = hair.zScale = 1 + 0.08F * down;
        for (ModelPart lock : locks) {
            lock.resetPose();
            PartPose stands = lock.getInitialPose();
            lock.zRot += Mth.sin(age * 0.08F + stands.x) * 0.14F * (1 - down);
            if (down == 0) continue;
            // Over the nearest edge of the head, but for the face.
            float x = stands.x, z = stands.z;
            boolean back = z > Math.abs(x) - 1 && z > 0;
            float overX = back ? Mth.clamp(x, -3.4F, 3.4F) : Math.copySign(OVER, x), overZ = back ? OVER : Mth.clamp(z, -1.5F, 3.4F);
            lock.x = Mth.lerp(down, stands.x, overX / hair.xScale);
            lock.z = Mth.lerp(down, stands.z, overZ / hair.zScale);
            lock.y = Mth.lerp(down, stands.y, DOWN / hair.yScale);
            lock.zRot = Mth.lerp(down, lock.zRot, back ? 0 : Math.copySign(0.12F, -x));
            lock.xRot = Mth.lerp(down, lock.xRot, back ? 0.12F : 0);
            lock.yScale = Mth.lerp(down, 1, 1.15F / hair.yScale);
        }
    }

    /** The pieces trail one behind another: in line with the back at speed, afloat over it at rest; and swing out behind each turn, the last of them the most. */
    private void hose(WaterInfected entity, float age, float partialTick) {
        float fast = entity.isInWater() ? Math.min(1, entity.walkAnimation.speed(partialTick)) : 1;
        float turns = Mth.wrapDegrees(entity.yBodyRot - entity.yBodyRotO) * Mth.DEG_TO_RAD;
        float sways = entity.isInWater() ? 1 : 0;
        for (int i = 0; i < hose.size(); i++) {
            ModelPart piece = hose.get(i);
            piece.resetPose();
            piece.xRot += IN_LINE[i] * fast * 0.75F + Mth.sin(age * 0.17F - i * 1.1F) * (0.05F + 0.04F * i) * sways;
            piece.zRot += Mth.clamp(turns * (1 + i), -0.5F, 0.5F) + Mth.sin(age * 0.11F - i * 0.9F) * (0.04F + 0.04F * i) * sways;
        }
    }
}
