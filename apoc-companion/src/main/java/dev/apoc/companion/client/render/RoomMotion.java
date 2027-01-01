package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Together;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The desk tools are illustrations. Never use, equip, consume or create real inventory items. */
final class RoomMotion {
    private RoomMotion() {}
    static ItemStack prop(Together.Pose pose) {
        return switch(pose) {
            case READ -> new ItemStack(Items.BOOK);
            case NOTES -> new ItemStack(Items.MAP);
            case TEA -> new ItemStack(Items.BOWL);
            default -> ItemStack.EMPTY;
        };
    }
    private static void bend(Rig rig,String name,float x,float y,float z) {
        var b=rig.bone(name);
        if(b!=null)b.updateRotation(b.getRotX()+x,b.getRotY()+y,b.getRotZ()+z);
    }
    static void apply(CompanionEntity c,Rig rig,float partial) {
        if(c.downed() || c.limp())return;
        var who=Closeness.of(c.character().getPath());
        float t=Together.age(c.reaction(),c.level().getGameTime())+partial;
        float w=Mth.clamp(t/14,0,1);
        float slow=Mth.sin(t*.075f), beat=Mth.sin(t*.205f);
        float lift=Mth.clamp((slow-.2f)*1.6f,0,1);
        var pose=c.togetherPose();
        switch(pose) {
            case READ, NOTES, TEA -> {
                float sip=pose==Together.Pose.TEA?lift:0;
                float turn=pose==Together.Pose.NOTES?.16f*beat:.035f*slow;
                bend(rig,"RightArm",w*(.68f+.24f*sip),-.15f*w,-.22f*w);
                bend(rig,"RightForeArm",w*(1.12f+.27f*sip),.24f*w,.12f*w);
                bend(rig,"RightHand",-.32f*w,turn*w,0);
                bend(rig,"LeftArm",(.54f+.16f*lift)*w,.16f*w,.24f*w);
                bend(rig,"LeftForeArm",w*(1.04f+turn),-.38f*w,0);
                bend(rig,"AllHead",w*(-.18f+.24f*sip),turn*w,.045f*slow);
            }
            case LISTEN -> {
                bend(rig,"UpBody",0,0,w*.068f*beat);
                bend(rig,"AllHead",.05f*slow,0,w*.09f*beat);
                bend(rig,"LeftArm",.24f*w,0,-w*.14f*beat);
                bend(rig,"RightForeArm",w*(.76f+.29f*beat),0,0);
            }
            case WARM -> {
                bend(rig,"RightArm",.83f*w,0,-.11f*w);
                bend(rig,"LeftArm",.82f*w,0,.11f*w);
                bend(rig,"RightForeArm",.58f*w,.31f*w,.19f*slow);
                bend(rig,"LeftForeArm",.58f*w,-.31f*w,-.19f*slow);
            }
            case LEAVES -> {
                bend(rig,"UpBody",-.125f*w,0,0);
                bend(rig,"RightArm",w*(.94f+.17f*slow),0,-.19f*w);
                bend(rig,"RightForeArm",w*(.33f+.22f*lift),.18f*w,0);
                bend(rig,"RightHand",0,.17f*beat,0);
            }
            case VIEW -> bend(rig,"AllHead",.19f*w,.32f*slow*w,.04f*slow);
            default -> { }
        }
        bend(rig,"Right_ear",.08f*who.ears*lift,0,.04f*slow);
        bend(rig,"Left_ear",.055f*who.ears*beat,0,-.04f*slow);
        bend(rig,"Tail",0,.06f*who.tail*slow,0);
        if (rig.bone("Tail2")!=null) {
            var front=net.minecraft.core.Direction.fromYRot(c.yBodyRot);
            var back=c.blockPosition().relative(front.getOpposite());
            if (!c.level().getBlockState(back).getCollisionShape(c.level(),back).isEmpty()) {
                var side=c.blockPosition().relative(front.getClockWise());
                boolean free=c.level().getBlockState(side).getCollisionShape(c.level(),side).isEmpty();
                // The base of a standing tail is higher than on the bench. Preserve its model-specific offset.
                var frames=new dev.apoc.companion.client.ragdoll.RigFrames(rig);
                var tail=rig.bone("Tail");
                if (tail!=null) {
                    double pivot=frames.of(tail).apply(dev.apoc.companion.client.ragdoll.RigFrames.pivot(tail))[1];
                    SofaMotion.tail(rig,frames,free?1:-1,who,t,true,pivot-11);
                }
            }
        }
    }
}
