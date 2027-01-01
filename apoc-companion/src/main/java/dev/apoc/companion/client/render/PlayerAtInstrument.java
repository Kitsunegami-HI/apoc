package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.compat.starbloom_orchestra.Performance;
import dev.apoc.companion.geo.cache.object.GeoBone;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Vector3f;

/** Right/up/back, in half-pixels. Keep the animated secondary bones and solve from the actual shoulder pivots. */
final class PlayerAtInstrument {
    private PlayerAtInstrument() {}

    private static Vector3f pivot(GeoBone bone) {
        return new Vector3f(bone.getPivotX(),bone.getPivotY(),bone.getPivotZ());
    }
    private static Vector3f at(RigFrames frames,GeoBone bone) {
        var v=frames.of(bone).apply(RigFrames.pivot(bone));
        return new Vector3f((float)v[0],(float)v[1],(float)v[2]);
    }
    private static void set(Rig rig,String key,float x,float y,float z) {
        var b=rig.bone(key);
        if (b!=null) b.updateRotation(x,y,z);
    }
    private static void aim(RigFrames f,GeoBone bone,GeoBone end,Vector3f dir) {
        var local=pivot(end).sub(pivot(bone));
        if (local.lengthSquared()<.0001f || dir.lengthSquared()<.0001f) return;
        var q=new Quaterniond().rotationTo(local.x,local.y,local.z,dir.x,dir.y,dir.z);
        RigFrames.turn(bone,RigFrames.localOf(f.of(bone.getParent()),new double[]{q.x,q.y,q.z,q.w}));
        f.clear();
    }

    private record Arm(GeoBone upper,GeoBone lower,GeoBone grip,float a,float b) {
        static Arm of(Rig r,String side) {
            var arm=r.bone(side+"Arm");
            var fore=r.bone(side+"ForeArm");
            var grip=r.bone(side+"HandLocator");
            if (grip==null) grip=r.bone(side+"Hand");
            if (arm==null || fore==null || grip==null) return null;
            return new Arm(arm,fore,grip,pivot(arm).distance(pivot(fore)),pivot(fore).distance(pivot(grip)));
        }
        void reach(RigFrames f,Vector3f target,float sign) {
            var start=at(f,upper);
            var axis=new Vector3f(target).sub(start);
            if (!axis.isFinite() || axis.lengthSquared()<.0001f) return;
            float length=Mth.clamp(axis.length(),Math.abs(a-b)+.015f,a+b-.018f);
            axis.normalize();
            var pole=new Vector3f(sign*.58f,-1,.38f);
            pole.fma(-pole.dot(axis),axis);
            if (pole.lengthSquared()<.0001f) pole.set(0,0,1).cross(axis);
            float mid=(a*a-b*b+length*length)/(2*length);
            var elbow=pole.normalize().mul(Mth.sqrt(Math.max(0,a*a-mid*mid))).fma(mid,axis);
            aim(f,upper,lower,elbow);
            aim(f,lower,grip,axis.mul(length).sub(elbow));
        }
    }

    static void apply(CompanionEntity c,Rig r,Performance m,float t) {
        var right=Arm.of(r,"Right");
        var left=Arm.of(r,"Left");
        var hip=r.bone("RightLeg");
        var knee=r.bone("RightLowerLeg");
        var root=r.bone("Root");
        if (right==null || left==null || hip==null || knee==null || root==null) return;
        boolean seated=m.seat()>0;
        float sway=Mth.sin(t*.103f);
        float lean=switch (m.mode()) {
            case "KEYS","HARP" -> .32f;
            case "MALLETS" -> .11f;
            default -> 0;
        };
        for (String key:new String[]{"Root","AllBody","DownBody","UpperBody","Arm","RightHand","LeftHand","Head"}) {
            set(r,key,0,0,0);
        }
        set(r,"UpBody",-lean-.012f*sway,0,0);
        set(r,"AllHead",lean*.46f-.066f,m.mode().equals("BOWED")?.16f:0,.023f*sway);
        float spread=m.mode().equals("BOWED")?.46f:m.mode().equals("MALLETS")?.27f:.105f;
        for (int k=-1;k<=1;k+=2) {
            String side=k==1?"Right":"Left";
            set(r,side+"Leg",seated?Mth.HALF_PI:0,seated?-spread*k:0,seated?0:.042f*k);
            set(r,side+"LowerLeg",seated?-Mth.HALF_PI:0,0,0);
            set(r,side+"Foot",0,0,0);
        }
        root.updatePosition(0,0,0);
        var f=new RigFrames(r);
        if (seated) {
            var point=at(f,hip);
            float edge=m.mode().equals("HANDHELD") ? 1.38f : .96f;
            float forward=Math.max(0,(m.edge()+edge)*2-pivot(hip).distance(pivot(knee))*Mth.cos(spread));
            root.updatePosition(0,m.seat()*2+1.92f-point.y,-forward);
            f.clear();
            for (String hem:new String[]{"RightKnitHem","LeftKnitHem","PetalTip","MoonTrain0"}) {
                var cloth=r.bone(hem);
                if (cloth!=null) cloth.setRotX(cloth.getRotX()+.53f);
            }
            SofaMotion.tail(r,f,1,Closeness.of(c.character().getPath()),t,false,m.seat()*2);
        }
        var rs=at(f,right.upper).mul(.5f);
        var ls=at(f,left.upper).mul(.5f);
        float reach=.486f*Math.min(right.a+right.b,left.a+left.b);
        m.grips(rs,ls,reach,t);
        right.reach(f,rs.mul(2),1);
        left.reach(f,ls.mul(2),-1);
    }
}
