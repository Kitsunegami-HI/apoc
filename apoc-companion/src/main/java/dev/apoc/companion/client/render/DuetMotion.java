package dev.apoc.companion.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Two bars per change of weight. The partner, player, hands and camera use the same server clock. */
public final class DuetMotion {
    private DuetMotion() {}
    private record Step(float period, float reach, float tilt, float delay) {
        float phase(float t) { return (t-delay)*Mth.TWO_PI/period; }
    }
    private static final Step SHOP = new Step(76,.114f,.15f,12);
    private static final Step SHADOW = new Step(94,.071f,-.04f,24);
    private static final Step SNOW = new Step(104,.086f,-.19f,15);
    private static final Step SHRINE = new Step(90,.127f,.12f,10);
    private static final Step LOP = new Step(86,.079f,-.10f,21);
    private static final Step PUP = new Step(70,.134f,.09f,8);
    private static final Step CACHE = new Step(96,.093f,-.13f,18);
    private static Step step(CompanionEntity c) {
        return switch (Closeness.of(c.character().getPath())) {
            case NEKOYASHIKI -> SHADOW;
            case KOTOBA -> SNOW;
            case KOSAKA_AKANE -> SHRINE;
            case UZUKI_AKARI -> LOP;
            case MAKINO_HARU -> PUP;
            case HAIBARA_YUI -> CACHE;
            default -> SHOP;
        };
    }

    static double shoulder(CompanionEntity c,float t) {
        var s=step(c);
        return CompanyMotion.weight(t,Pose.DANCE.duration)*s.reach*Mth.sin(s.phase(t))*8*Palm.UNIT;
    }

    static void place(CompanionEntity c, Rig rig, PoseStack stack, float t, float w) {
        Step s = step(c);
        float a = s.phase(t);
        if (c.togetherPose() == Pose.DANCE) {
            stack.translate(w*s.reach*Mth.sin(a),0,w*.051*Mth.sin(2*a));
            stack.mulPose(Axis.YP.rotation(w*(s==SHRINE?.29f:.18f)*Mth.sin(a-.49f)));
        } else {
            var head = rig.bone("Head");
            float height = head == null ? 1.15f : head.getPivotY()/32;
            // Leave room for the temple and fringe when she leans into the shoulder.
            stack.translate(-.037*w,0,w*(-.033f+Mth.clamp((height-1.07f)*.26f,0,.045f)+.010f*Mth.sin(a)));
        }
    }

    private static void pose(Rig rig, String name, float w, float x, float y, float z) {
        var b = rig.bone(name);
        if (b!=null) b.updateRotation(Mth.lerp(w,b.getRotX(),x),Mth.lerp(w,b.getRotY(),y),Mth.lerp(w,b.getRotZ(),z));
    }
    private static void nudge(Rig rig, String name, float x, float y, float z) {
        var b = rig.bone(name);
        if (b!=null) b.updateRotation(b.getRotX()+x,b.getRotY()+y,b.getRotZ()+z);
    }
    static void animate(CompanionEntity c, Rig rig, float t, float w) {
        Step s=step(c);
        float a=s.phase(t), sway=Mth.sin(a), beat=Mth.cos(a), pulse=Mth.sin(a*.68f);
        boolean dance=c.togetherPose()==Pose.DANCE;
        float look=.5f+.5f*Mth.sin(.43f*a);
        var head=rig.bone("Head");
        float gaze=Mth.clamp(.20f+(1.13f-(head==null?1.13f:head.getPivotY()/32))*.88f,.09f,.37f);
        float nod=s==LOP?.119f*Mth.sin(3*a):s==PUP?.063f*Mth.sin(2*a):s==SNOW?-.074f:.025f*beat;
        pose(rig,"Head",w,0,0,0);
        pose(rig,"AllHead",w,gaze+nod+(dance?0:.09f*look),dance?-.16f*sway:-.19f+.24f*look,
                s.tilt*(dance?beat:.85f)+.042f*sway);
        pose(rig,"UpBody",w,dance?.035f*beat:-.248f+.031f*pulse,dance?.103f*sway:-.13f,
                dance?-.063f*sway:-.138f+.038f*pulse);
        for (int k=-1;k<=1;k+=2) {
            String arm=k==1?"Right":"Left";
            if (dance) {
                float lift=Math.max(0,k*beat), accent=lift*lift;
                float rise=(k>0?.17f:-.07f)+.078f*beat;
                pose(rig,arm+"Arm",w,.91f+rise+.098f*sway,-k*.22f,-k*(.37f+.064f*beat));
                pose(rig,arm+"ForeArm",w,.73f+.10f*beat,-k*.22f,0);
                pose(rig,arm+"Leg",w,.15f*accent+.07f*k*sway,0,-s.reach*sway*.99f);
                pose(rig,arm+"LowerLeg",w,-.28f*accent,0,0);
                pose(rig,arm+"Foot",w,.12f*accent,0,s.reach*sway);
            } else {
                float reach=k>0?.84f:.72f;
                pose(rig,arm+"Arm",w,reach+.07f*pulse,-k*.16f,-k*(k>0?.51f:.36f));
                pose(rig,arm+"ForeArm",w,.91f+.12f*pulse,-k*.74f,0);
            }
            float flick=s==SHOP?.25f*look:s==SHADOW?.07f*beat:s==PUP?.20f*sway:.09f*pulse;
            nudge(rig,arm+"_ear",-.13f*w,k*.07f*w,k*(.15f+flick)*w);
            nudge(rig,arm+"Lop",(.11f+.085f*beat)*w,k*.17f*w,k*.17f*w);
            nudge(rig,arm+"KnitHem",.12f*w,0,0);
        }
        float wave=Closeness.of(c.character().getPath()).tail*Mth.sin(a*(s==PUP?2:1)-.42f);
        nudge(rig,"Tail",.045f*w,w*((dance?0:-.56f)+.23f*wave),0);
        nudge(rig,"Tail2",0,w*((dance?0:-.21f)+.12f*wave),0);
        nudge(rig,"Twin1",0,.12f*w*beat,.065f*w*pulse);
    }

    public static CompanionEntity partner(Player p) {
        for (var c:p.level().getEntitiesOfClass(CompanionEntity.class,p.getBoundingBox().inflate(1.75))) {
            Pose pose=c.togetherPose();
            if (pose.duet() && p.getUUID().equals(c.getOwnerUUID()) && Together.part(c.reaction())==pose
                    && c.isAlive() && !c.isInvisible() && !c.limp() && !c.downed() && !c.isPassenger()
                    && pose.spot(p.position(),p.yBodyRot).distanceToSqr(c.position())<.64) return c;
        }
        return null;
    }

    static float time(CompanionEntity c,float pt) {
        return Together.age(c.reaction(),c.level().getGameTime())+pt;
    }

    public static void follow(CompanionEntity c, HumanoidModel<?> m, float pt) {
        float t=time(c,pt), w=CompanyMotion.weight(t,c.togetherPose().duration);
        float a=step(c).phase(t), sway=Mth.sin(a);
        boolean dance=c.togetherPose()==Pose.DANCE;
        m.head.yRot=Mth.lerp(w,m.head.yRot,dance?.17f*sway:.65f);
        m.head.xRot=Mth.lerp(w,m.head.xRot,(dance?.20f:.30f)+.042f*Mth.cos(a));
        m.hat.copyFrom(m.head);
        m.body.zRot=w*(dance?.07f*sway:.082f);
        if (!dance) return;
        // Transfer weight through the hips. The free toe rises while the supporting foot stays planted.
        float shift=w*step(c).reach*Mth.sin(a)*8;
        m.body.x+=shift;
        m.head.x+=shift;
        m.hat.copyFrom(m.head);
        m.leftArm.x+=shift;
        m.rightArm.x+=shift;
        m.leftLeg.x+=shift;
        m.rightLeg.x+=shift;
        m.leftLeg.y-=w*.57f*Math.max(0,-Mth.cos(a));
        m.rightLeg.y-=w*.57f*Math.max(0,Mth.cos(a));
        m.leftLeg.xRot=-w*.154f*Mth.cos(a);
        m.rightLeg.xRot=-m.leftLeg.xRot;
        m.leftLeg.zRot=-shift/12f;
        m.rightLeg.zRot=m.leftLeg.zRot;
    }

    public record CameraView(Vec3 eye,float yaw,float pitch) {}
    public static CameraView view(Player p, net.minecraft.client.Camera camera,boolean reverse,float pt) {
        var c=partner(p);
        if (c==null) return null;
        float w=CompanyMotion.weight(time(c,pt),c.togetherPose().duration);
        boolean dance=c.togetherPose()==Pose.DANCE;
        var f=Vec3.directionFromRotation(0,Mth.rotLerp(pt,p.yBodyRotO,p.yBodyRot));
        var left=new Vec3(f.z,0,-f.x);
        var center=p.getPosition(pt).add(f.scale(dance?.44:.18)).add(left.scale(dance?0:.24)).add(0,1.02,0);
        var offset=dance ? left.scale(reverse?2.08:-2.08).add(f.scale(reverse?1.14:-1.14))
                : left.scale(reverse?1.5:-1.35).add(f.scale(reverse?-1.61:1.55));
        var eye=camera.getPosition().lerp(center.add(offset).add(0,.34,0),w);
        var ray=p.level().clip(new net.minecraft.world.level.ClipContext(center,eye,
                net.minecraft.world.level.ClipContext.Block.VISUAL,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        if (ray.getType()!=net.minecraft.world.phys.HitResult.Type.MISS) eye=center.lerp(ray.getLocation(),.91);
        var d=center.subtract(eye);
        if (d.horizontalDistance()<1.06) return null;
        return new CameraView(eye,Mth.rotLerp(w,camera.getYRot(),(float)Math.toDegrees(Math.atan2(-d.x,d.z))),
                Mth.lerp(w,camera.getXRot(),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance()))));
    }
}
