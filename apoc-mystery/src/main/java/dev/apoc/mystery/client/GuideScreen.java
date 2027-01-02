package dev.apoc.mystery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mystery.Guide;
import dev.apoc.mystery.Landmark;
import dev.apoc.mystery.Mystery;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;

/** The same sheet and ink are used in first person and in the enlarged view. */
@EventBusSubscriber(modid=Mystery.ID,value=Dist.CLIENT)
public final class GuideScreen extends Screen {
    private static final ResourceLocation MAP=ResourceLocation.fromNamespaceAndPath(Mystery.ID,"textures/gui/village.png");
    private static final ResourceLocation NAMES=ResourceLocation.fromNamespaceAndPath(Mystery.ID,"textures/gui/names.png");
    private static final int SIZE=1152;
    private static final long[] revealed=new long[Landmark.values().length];
    private static CompoundTag page;
    private static long received;

    private GuideScreen() { super(Component.translatable("item.apoc_mystery.guide")); }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) { page=null; }

    private static boolean here(Minecraft mc,CompoundTag data) {
        if (mc.player==null || !mc.player.isAlive() || data==null ||
                !mc.player.level().dimension().location().toString().equals("apoc_instance:open_air")) return false;
        BlockPos p=mc.player.blockPosition().subtract(BlockPos.of(data.getLong("Origin")));
        return p.getX()>=0 && p.getZ()>=0 && p.getX()<144 && p.getZ()<144;
    }

    public static void receive(Guide.Sheet sheet) {
        Minecraft mc=Minecraft.getInstance();
        if (!here(mc,sheet.data())) return;
        int old=here(mc,page)?visible():0;
        page=sheet.data();
        received=mc.player.tickCount;
        for (Landmark l:Landmark.values()) {
            if ((visible() & ~old & l.bit())!=0) revealed[l.ordinal()]=received;
        }
        if (sheet.open() && mc.screen==null && mc.player.isHolding(Guide.PAPER.get())) mc.setScreen(new GuideScreen());
    }

    private static int visible() {
        return page.getInt("Names") | (page.getInt("Act")>=2 ? Landmark.GUEST.bit() : 0);
    }

    private static int title(Landmark l) {
        if (page.getInt("Act")<4) return l.ordinal();
        return switch (l) {
            case GATE -> 18;
            case STAGE -> 19;
            case SHEN -> 20;
            case TEMPLE -> 21;
            case HALL -> 22;
            default -> l.ordinal();
        };
    }

    private static int x(Landmark l) {
        return switch(l) {
            case IMAGE -> 97;
            case GUEST -> 122;
            case HALL -> 105;
            case RAFT -> 123;
            default -> l.x;
        }*8;
    }
    private static int y(Landmark l) {
        return switch(l) {
            case IMAGE -> 10;
            case GUEST -> 49;
            case STREAM -> 62;
            case BACK -> 35;
            case GATE -> 133;
            case STAGE -> 51;
            case TEMPLE -> 27;
            case MARKET -> 112;
            default -> l.z;
        }*8;
    }

    @FunctionalInterface
    private interface Draw {
        void part(ResourceLocation texture,int left,int top,int size,int u,int v,int width,int height,int atlasW,int atlasH);
    }

    private static void draw(Minecraft mc,Draw brush) {
        brush.part(MAP,0,0,SIZE,0,0,SIZE,SIZE,SIZE,SIZE);
        if (!here(mc,page) || Math.abs(mc.player.tickCount-received)>60) return;
        for (Landmark l:Landmark.values()) {
            if ((visible() & l.bit())==0) continue;
            int i=title(l);
            int cut=Math.clamp((mc.player.tickCount-revealed[l.ordinal()]+1)*16,0,256);
            if (cut>0) brush.part(NAMES,x(l)-88,y(l)-22,176,i%4*256,i/4*64,cut,64,1024,512);
        }
        if (page.getInt("Act")==5) brush.part(NAMES,410,518,336,768,320,256,64,1024,512);
    }

    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        if (!event.getItemStack().is(Guide.PAPER.get())) return;
        Minecraft mc=Minecraft.getInstance();
        var player=mc.player;
        if (player==null) return;
        event.setCanceled(true);
        PoseStack poses=event.getPoseStack();
        var buffers=event.getMultiBufferSource();
        int light=event.getPackedLight();
        boolean main=event.getHand()==InteractionHand.MAIN_HAND;
        boolean both=main && player.getOffhandItem().isEmpty();
        HumanoidArm arm=main ? player.getMainArm() : player.getMainArm().getOpposite();
        float side=arm==HumanoidArm.RIGHT ? 1 : -1;
        float tilt=Mth.clamp((48-event.getInterpolatedPitch())/52,0,1);
        tilt=.5f-.5f*Mth.cos(tilt*Mth.PI);
        float swing=Mth.sin(Mth.PI*Mth.sqrt(event.getSwingProgress()));
        poses.pushPose();
        poses.translate(both?0:side*.39f, (both?-.018f:-.20f)-tilt*(both?.46f:.11f)-event.getEquipProgress()*.95f,
                -.79f-swing*.15f);
        poses.mulPose(Axis.XP.rotationDegrees((both?-77:-24)*tilt+12*swing));
        if (!player.isInvisible()) {
            PlayerRenderer renderer=(PlayerRenderer)mc.getEntityRenderDispatcher().getRenderer(player);
            for (HumanoidArm hand:HumanoidArm.values()) {
                if (!both && hand!=arm) continue;
                float sign=hand==HumanoidArm.RIGHT?1:-1;
                poses.pushPose();
                if (!both) poses.translate(-sign*.17f,-.07f,0);
                else poses.translate(-sign*.04f,.04f,0);
                poses.mulPose(Axis.YP.rotationDegrees(182));
                poses.mulPose(Axis.XP.rotationDegrees(45));
                poses.mulPose(Axis.ZP.rotationDegrees(-sign*41));
                poses.translate(sign*.30f,-1.1f,.45f);
                if (hand==HumanoidArm.RIGHT) renderer.renderRightHand(poses,buffers,light,player);
                else renderer.renderLeftHand(poses,buffers,light,player);
                poses.popPose();
            }
        }
        float size=(both?.902f:.57f)/SIZE;
        poses.scale(size,-size,size);
        poses.translate(-SIZE/2f,-SIZE/2f,0);
        Matrix4f pose=poses.last().pose();
        // Use the item light for both layers. Winding accounts for Y pointing down on paper.
        draw(mc,(texture,left,top,span,u,v,w,h,aw,ah)->{
            VertexConsumer out=buffers.getBuffer(RenderType.text(texture));
            float right=left+span*w/(float)(texture==MAP?SIZE:256);
            float bottom=top+span*h/(float)(texture==MAP?SIZE:256);
            float z=texture==MAP?0:1;
            float u0=(float)u/aw, u1=(float)(u+w)/aw, v0=(float)v/ah, v1=(float)(v+h)/ah;
            out.addVertex(pose,left,bottom,z).setColor(-1).setUv(u0,v1).setLight(light);
            out.addVertex(pose,right,bottom,z).setColor(-1).setUv(u1,v1).setLight(light);
            out.addVertex(pose,right,top,z).setColor(-1).setUv(u1,v0).setLight(light);
            out.addVertex(pose,left,top,z).setColor(-1).setUv(u0,v0).setLight(light);
        });
        poses.popPose();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (!here(minecraft,page) || !minecraft.player.isHolding(Guide.PAPER.get())) onClose();
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==1) onClose();
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        int side=Math.min(width,height)-6, left=(width-side)/2, top=(height-side)/2;
        float scale=(float)side/SIZE;
        g.fill(0,0,width,height,0x990e1010);
        g.pose().pushPose();
        g.pose().translate(left,top,0);
        g.pose().scale(scale,scale,1);
        draw(minecraft,(texture,x,y,span,u,v,w,h,aw,ah)->{
            int unit=texture==MAP?SIZE:256;
            g.blit(texture,x,y,span*w/unit,span*h/unit,u,v,w,h,aw,ah);
        });
        g.pose().popPose();
        if (!here(minecraft,page)) return;
        for (Landmark l:Landmark.values()) {
            if ((visible() & l.bit())==0 || Math.abs((mx-left)/scale-x(l))>66 || Math.abs((my-top)/scale-y(l))>23) continue;
            boolean note=l.clue!=null && (page.getInt("Notes") & l.bit())!=0;
            String key=note ? l.clue.name().toLowerCase(Locale.ROOT) :
                    "guide."+(title(l)>=18?"strange.":"name.")+l.key();
            g.renderTooltip(font,font.split(Component.translatable("apoc_mystery."+key),Math.min(155,width/2)),mx,my);
            break;
        }
    }
}
