package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Sofa;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.ragdoll.Maths;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Model units, after animation and spring sampling. Nothing here moves the entity or the player's camera. */
public final class SofaMotion {
    private SofaMotion() {}

    private static void add(Rig r, String name, float x, float y, float z) {
        var b=r.bone(name);
        if (b!=null) b.updateRotation(b.getRotX()+x,b.getRotY()+y,b.getRotZ()+z);
    }

    static void apply(CompanionEntity c, Rig rig, float pt) {
        var s=Sofa.at(c.level(),c.blockPosition());
        if (s==null || c.downed() || c.limp()) return;
        var style=Closeness.of(c.character().getPath());
        float ticks=Math.max(0,Together.age(c.reaction(),c.level().getGameTime())+pt);
        boolean both=Together.reply(c.reaction())!=Closeness.Reply.NONE;
        float side=Together.opposite(c.reaction())?-1:1;
        float beat=Mth.sin(ticks*(style==Closeness.MAKINO_HARU?.21f:.102f));
        float glance=(.5f+.5f*Mth.cos(ticks*.044f))*(both?1:.55f);
        float hello=Mth.sin(Mth.clamp(ticks/42,0,1)*Mth.PI);
        String near=side>0?"Right":"Left";
        String far=side>0?"Left":"Right";
        boolean bright=Together.reply(c.reaction())==Closeness.Reply.PLAYFUL;
        float turn=both?.14f+(bright?.33f:.25f)*glance:.34f*glance;
        if (style==Closeness.NEKOYASHIKI) turn*=.56f;
        // Return the owner's glance. A camera already beside her face needs much less head travel.
        var head=rig.bone("AllHead");
        var mc=net.minecraft.client.Minecraft.getInstance();
        if (both && head!=null && mc.player!=null && mc.options.getCameraType().isFirstPerson()
                && c.getOwner()==mc.player && mc.getCameraEntity()==mc.player && Sofa.neighbours(mc.player,c)) {
            var lens=mc.gameRenderer.getMainCamera();
            var front=net.minecraft.world.phys.Vec3.atLowerCornerOf(s.front().getNormal());
            var to=c.getPosition(pt).add(front.scale(.16)).add(0,.64,0).subtract(lens.getPosition());
            float focus=Mth.clamp(((float)mc.player.getLookAngle().dot(to.normalize())-.5f)*2.6f,0,1);
            float swivel=(float)Math.atan2(to.horizontalDistance(),-front.dot(to));
            float desired=Mth.clamp(swivel-.28f,.34f,1.31f);
            float gaze=focus*Mth.clamp(ticks/14f,0,1);
            turn=Mth.lerp(gaze,turn,desired+side*head.getRotY());
            add(rig,"AllHead",.21f*gaze,0,0);
        }
        add(rig,"AllHead",.035f*beat,-side*turn,-.044f*side*glance);
        // Hands rest over the lap. Fold the inside elbow before offering the adjoining seat.
        for (int k=-1;k<=1;k+=2) {
            String n=k==1?"Right":"Left";
            var arm=rig.bone(n+"Arm");
            if (arm!=null) arm.updateRotation(.54f,-k*.13f,k*.19f);
            var fore=rig.bone(n+"ForeArm");
            if (fore!=null) fore.updateRotation(.53f+(style==Closeness.NEKOYASHIKI?.18f:0),k*.38f,0);
        }
        if (!both) add(rig,near+"ForeArm",-.18f,.4f*side*hello,side*.35f*hello);
        switch (style) {
            case SENRYOU -> {
                if (bright) add(rig,near+"ForeArm",.23f*hello,side*.21f*hello,0);
                add(rig,near+"Arm",.36f*hello,0,.21f*side*hello);
                add(rig,near+"_ear",.17f*hello,0,side*.21f*hello);
            }
            case NEKOYASHIKI -> {
                add(rig,near+"_ear",0,-.29f*side*glance,.19f*side*hello);
                add(rig,"Twin1",.12f*beat,0,.08f*glance);
            }
            case KOTOBA -> {
                add(rig,"AllHead",-.12f-.07f*beat,0,-side*.14f);
                add(rig,far+"ForeArm",.22f,0,0);
            }
            case KOSAKA_AKANE -> {
                add(rig,far+"ForeArm",.66f*glance,side*.19f,0);
                add(rig,"AllHead",.08f,0,side*.09f*hello);
            }
            case UZUKI_AKARI -> {
                add(rig,near+"Lop",.19f+.07f*beat,side*.16f,side*.11f);
                add(rig,far+"ForeArm",.41f*hello,0,side*.16f);
            }
            case MAKINO_HARU -> {
                add(rig,"RightLowerLeg",.14f*beat,0,0);
                add(rig,"LeftLowerLeg",-.14f*beat,0,0);
                add(rig,near+"_ear",.16f*beat,0,.12f*side);
            }
            case HAIBARA_YUI -> {
                add(rig,near+"Arm",.29f*hello,-side*.23f*hello,0);
                add(rig,far+"ForeArm",.25f*glance,0,-side*.12f*hello);
            }
            default -> { }
        }
        if (s.window()) {
            // Turn toward the end of the sill, then back toward company. Keep both heels off the drawer.
            float watch=both?1-glance:.86f;
            add(rig,"UpBody",.028f*beat,side*.19f*watch,side*.045f*watch);
            add(rig,"AllHead",.105f*watch,side*.34f*watch,side*.05f*beat);
            add(rig,far+"Arm",.065f,side*.15f,-side*.11f);
            add(rig,far+"ForeArm",.14f*watch,side*.24f,0);
            add(rig,near+"LowerLeg",.064f*beat,0,0);
            if (style==Closeness.HAIBARA_YUI || style==Closeness.SENRYOU) {
                add(rig,far+"Arm",.43f*watch,-.18f*side*watch,0);
                add(rig,far+"Hand",.13f,.15f*beat,0);
            }
        }
        var hip=rig.bone("RightLeg");
        var root=rig.bone("Root");
        if (hip==null || root==null) return;
        var frames=new RigFrames(rig);
        double y=frames.of(hip).apply(RigFrames.pivot(hip))[1];
        // The same clip can have a different root offset on a tall or booted variant.
        root.updatePosition(root.getPosX(),root.getPosY()+(float)(3.08-y),root.getPosZ()-5.25f);
        frames.clear();
        for (String cloth : HEMS) {
            var b=rig.bone(cloth);
            if (b!=null) add(rig,cloth,.55f,0,0);
        }
        var outside=s.pos().relative(side>0?s.front().getCounterClockWise():s.front().getClockWise());
        boolean wall=!c.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new net.minecraft.world.phys.AABB(outside).inflate(.1),e->e!=c).isEmpty() || !c.level().getBlockState(outside.above()).getCollisionShape(c.level(),outside.above()).isEmpty()
                || c.level().getBlockState(outside).isFaceSturdy(c.level(),outside,s.front());
        tail(rig,frames,-side,style,ticks,wall,0);
    }

    private static final String[] HEMS={"RightKnitHem","LeftKnitHem","SlipYoke","PetalTip","MoonTrain0"};
    private static final String[] TAIL={"Tail","Tail2","Tail3","Tail4","Tail5","Tail6","Tail7","Tail8","Tail9","Tail10"};

    /** Steer actual segments around the outside thigh. Preserve length and roll, including the fork on Tail7. */
    static void tail(Rig rig,RigFrames frames,float side,Closeness style,float t,boolean wall,double floor) {
        if (rig.bone("Tail2")==null) return;
        boolean broad=style==Closeness.HAIBARA_YUI || style==Closeness.KOSAKA_AKANE;
        float wave=Mth.sin(t*(style==Closeness.MAKINO_HARU?.18f:.079f))*style.tail;
        double width=wall?(broad?9:11):(broad?14:12);
        double rise=floor+(broad?11:7.8);
        for (int i=0;i<9;i++) {
            var b=rig.bone(TAIL[i]);
            var child=rig.bone(TAIL[i+1]);
            if (b==null || child==null || child.getParent()!=b) break;
            child.updatePosition(0,0,0);
            var f=frames.of(b);
            double[] at=f.apply(RigFrames.pivot(b));
            double[] dir=Maths.rot(f.q(),Maths.sub(RigFrames.pivot(child),RigFrames.pivot(b)));
            double dx=side*(i<3?width*.77:width)-at[0];
            double dy=rise+(i>5?wave*1.2:0)-at[1];
            double dz=(i<3?6.4:i<6?1.6:-12)-at[2];
            if (i>5) dx+=side*wave;
            var v=new Vector3d(dir[0],dir[1],dir[2]);
            var aim=new Vector3d(dx,dy,dz);
            if (aim.lengthSquared()<.01 || v.lengthSquared()<.01) continue;
            // Keep a little of the current tip deflection instead of applying a second spring.
            aim.normalize().lerp(v.normalize(),i<3?.045:.12).normalize();
            var delta=new Quaterniond().rotationTo(v,aim);
            var q=Maths.qmul(new double[]{delta.x,delta.y,delta.z,delta.w},f.q());
            RigFrames.turn(b,RigFrames.localOf(frames.of(b.getParent()),q));
            frames.clear();
        }
    }
}
