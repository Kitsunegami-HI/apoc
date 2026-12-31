package dev.apoc.companion.compat.starbloom_orchestra;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.companion.CompanionEntity;
import java.lang.reflect.Method;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** Client-only. Pose, tools and hand targets are sampled from the same instrument frame. */
public record Performance(Object frame,String mode,float seat,float edge) {
    private record Reader(Method of,Method mode,Method seat,Method edge,Method grips,Method draw) {
        static Reader bind() {
            if (!Orchestra.loaded()) return null;
            try {
                var api=Class.forName("dev.starbloom.orchestra.client.music.PerformerFrame");
                return new Reader(api.getMethod("of",LivingEntity.class),api.getMethod("mode"),api.getMethod("seat"),
                        api.getMethod("edge"),api.getMethod("grips",Vector3f.class,Vector3f.class,float.class,float.class),
                        api.getMethod("draw",PoseStack.class,MultiBufferSource.class,int.class));
            } catch (ReflectiveOperationException | LinkageError ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Starbloom instrument poses unavailable",ex);
                return null;
            }
        }
    }
    private static final Reader READER=Reader.bind();
    public static Performance of(CompanionEntity c) {
        if (READER==null || !c.isPassenger() || c.downed() || c.limp() || !c.isAlive()) return null;
        var f=Orchestra.call(READER.of,null,c);
        if (f==null || !(Orchestra.call(READER.mode,f) instanceof String mode)
                || !(Orchestra.call(READER.seat,f) instanceof Float seat)
                || !(Orchestra.call(READER.edge,f) instanceof Float edge)) return null;
        return new Performance(f,mode,seat,edge);
    }
    public void grips(Vector3f right,Vector3f left,float reach,float time) {
        Orchestra.call(READER.grips,frame,right,left,reach,time);
    }
    public void draw(PoseStack pose,MultiBufferSource buffers,int light) {
        pose.pushPose();
        try {
            pose.scale(2,2,2);
            Orchestra.call(READER.draw,frame,pose,buffers,light);
        } finally { pose.popPose(); }
    }
}
