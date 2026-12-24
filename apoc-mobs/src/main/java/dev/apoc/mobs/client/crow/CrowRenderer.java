package dev.apoc.mobs.client.crow;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.crow.Crow;
import dev.apoc.mobs.crow.CrowGait;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws a {@link Crow}: puts {@link CrowActs} together out of what it is about ({@link CrowGait}). */
public class CrowRenderer extends MobRenderer<Crow, CrowModel<Crow>> {
    public CrowRenderer(EntityRendererProvider.Context context) {
        super(context, new Posed(context), 0.16F);
    }

    @Override
    public ResourceLocation getTextureLocation(Crow crow) {
        return CrowModel.TEXTURE;
    }

    /** In the air it climbs, dives and leans as a whole. */
    @Override
    protected void setupRotations(Crow crow, PoseStack pose, float age, float bodyYaw, float partial, float scale) {
        super.setupRotations(crow, pose, age, bodyYaw, partial, scale);
        float air = 1 - crow.gait.fold(partial);
        if (air < 0.01F || crow.isDeadOrDying()) return;
        pose.translate(0, 0.22F, 0);
        pose.mulPose(Axis.XP.rotationDegrees(crow.gait.pitch(partial) * air));
        pose.mulPose(Axis.ZP.rotationDegrees(crow.gait.bank(partial) * air));
        pose.translate(0, -0.22F, 0);
    }

    private static final class Posed extends CrowModel<Crow> {
        Posed(EntityRendererProvider.Context context) {
            super(context.bakeLayer(LAYER));
        }

        @Override
        public void setupAnim(Crow crow, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
            pose(of(crow, age, headYaw, headPitch));
        }
    }

    static CrowPose of(Crow crow, float age, float headYaw, float headPitch) {
        CrowGait g = crow.gait;
        float partial = age - crow.tickCount;
        int seed = crow.getUUID().hashCode();
        float watch = g.watch(partial), sleep = g.sleep(partial), fold = g.fold(partial);
        CrowPose p = CrowActs.standing(seed, age);
        if (watch > 0) p = mix(p, CrowActs.watching(seed, age, headYaw, headPitch), watch);
        if (sleep > 0) {
            // The bill in the feathers of the back.
            float side = (seed & 1) == 0 ? 105 : -105;
            CrowPose rest = CrowPose.STANDING.withHead(side, 34, side > 0 ? 14 : -14).withPuff(0.8F).withBreath(age * 0.09F + seed);
            p = mix(p, rest, sleep);
        }
        p = p.withWalk(g.walk(partial));
        if (fold < 1) {
            float glide = g.glide(partial), tail = g.tail(partial);
            p = new CrowPose(p.walk(), p.headYaw() * fold, p.headPitch() * fold, p.headTilt() * fold, g.wing(partial), fold, 0.93F * glide, tail, 0, 0, 0, p.breath());
        }
        float since = g.since(age);
        return switch (g.act()) {
            case Crow.CAW, Crow.ALARM -> CrowActs.caw(p, since);
            case Crow.SERIES -> since < 4 * CrowActs.EVERY ? CrowActs.caw(p, since % CrowActs.EVERY) : p;
            case Crow.RATTLE -> since < 16 ? p.withBeak(0.35F * Mth.abs(Mth.sin(since * 1.3F))).withPuff(Math.max(p.puff(), 0.6F * Mth.sin(Mth.PI * since / 16))) : p;
            case Crow.RUFFLE -> fold > 0.95F ? CrowActs.ruffle(p, since) : p;
            case Crow.WIPE -> fold > 0.95F ? CrowActs.wipe(p, since) : p;
            case Crow.PECK -> since < 8 && fold > 0.95F ? peck(p, since) : p;
            case Crow.HOP -> since < 6 && fold > 0.95F ? p.withWalk(-Mth.TWO_PI * Math.max(since, 0.01F) / 6) : p;
            default -> p;
        };
    }

    /** Down with the bill and up again. */
    private static CrowPose peck(CrowPose p, float t) {
        float down = Mth.sin(Mth.PI * Mth.clamp(t / 8, 0, 1));
        down = Mth.sqrt(down);
        return p.withHead(p.headYaw() * (1 - down), Mth.lerp(down, p.headPitch(), 72), p.headTilt() * (1 - down)).withCrouch(Math.max(p.crouch(), down));
    }

    private static CrowPose mix(CrowPose a, CrowPose b, float t) {
        return t >= 1 ? b : new CrowPose(a.walk(), Mth.lerp(t, a.headYaw(), b.headYaw()), Mth.lerp(t, a.headPitch(), b.headPitch()), Mth.lerp(t, a.headTilt(), b.headTilt()), a.wing(), a.fold(), a.glide(),
                Mth.lerp(t, a.tail(), b.tail()), Mth.lerp(t, a.beak(), b.beak()), Mth.lerp(t, a.crouch(), b.crouch()), Mth.lerp(t, a.puff(), b.puff()), b.breath());
    }
}
