package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.compat.starbloom_orchestra.Orchestra;
import dev.apoc.companion.gametest.MusicGameTests;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Squads;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Development-only integrated world. Uses real orders, live packets, the cabin's bounds and the actual advancement. */
@EventBusSubscriber(modid=ApocCompanion.MODID,value=Dist.CLIENT)
public final class MusicScenes {
    private record Artist(String role,String block,int x,int z,Direction face,String bench) {}
    private static final Direction N=Direction.NORTH,S=Direction.SOUTH;
    private static final Artist[] CAST={
        new Artist("senryou","electronic_keyboard",-7,-2,N,"starbloom_duet_bench"),
        new Artist("nekoyashiki","hexen_music_stand",-3,-2,N,"pedalboard"),
        new Artist("kotoba","hexen_cello",2,-3,S,null),
        new Artist("kosaka_akane","hexen_concert_harp",6,-2,S,"starbloom_bench"),
        new Artist("uzuki_akari","hexen_music_stand",-5,2,N,"starbloom_bench"),
        new Artist("makino_haru","drum_kit",0,2,S,null),
        new Artist("haibara_yui","hexen_glockenspiel",5,2,N,null)
    };
    private static final CompanionEntity[] cast=new CompanionEntity[CAST.length];
    private static final BlockPos[] seats=new BlockPos[CAST.length];
    private static BlockPos origin;
    private static int phase,tick,shot,heard;
    private static final double[][] VIEWS={{-1.63,.28},{-.95,1.63},{-1.58,1.21},{-1.90,.04},{-1.18,1.49},{-1.45,-1.22},{-1.54,1.13}};
    private static final double[][] ALT={{1.54,1.3},{1.43,1.31},{1.42,1.08},{1.83,-.35},{1.4,.76},{-.97,1.99},{1.42,-.61}};
    private static CompletableFuture<?> pending;
    private static ResourceLocation star(String path) {return ResourceLocation.fromNamespaceAndPath("starbloom_orchestra",path);}

    private static void cabin(ServerPlayer p) throws Exception {
        String ns="dev.apoc.ark.cabin.";
        var cabins=Class.forName(ns+"Cabins");
        var state=Class.forName(ns+"CabinState");
        var tier=Class.forName(ns+"CabinTier");
        var server=p.server;
        var l=(ServerLevel)cabins.getMethod("level",net.minecraft.server.MinecraftServer.class).invoke(null,server);
        var store=state.getMethod("get",net.minecraft.server.MinecraftServer.class).invoke(null,server);
        var home=state.getMethod("give",UUID.class,String.class).invoke(store,p.getUUID(),"music");
        var plot=home.getClass().getMethod("plot").invoke(home);
        origin=(BlockPos)plot.getClass().getMethod("centre").invoke(plot);
        state.getMethod("setTier",home.getClass(),tier).invoke(store,home,tier.getField("T5").get(null));
        Class.forName(ns+"CabinRoom").getMethod("build",ServerLevel.class,home.getClass(),tier).invoke(null,l,home,null);
        for(int x=-11;x<=11;x++)for(int z=-7;z<=9;z++){
            var at=origin.offset(x,0,z);
            for (int y=0;y<6;y++) l.removeBlock(at.above(y),false);
            l.setBlockAndUpdate(at.below(),(z==0 || z==4?Blocks.DARK_OAK_PLANKS:Blocks.SPRUCE_PLANKS).defaultBlockState());
            if (z==-7) for(int y=0;y<6;y++)l.setBlockAndUpdate(at.above(y),
                    (y==0 || y==5?Blocks.DARK_OAK_PLANKS:x%4==0?Blocks.STRIPPED_CHERRY_LOG:
                            Math.abs(x)%4==2 && y==3?Blocks.OCHRE_FROGLIGHT:Blocks.CYAN_TERRACOTTA).defaultBlockState());
            if (z==0 && x%3==0 || z==5 && x%4==0) l.setBlockAndUpdate(at.below(),Blocks.OCHRE_FROGLIGHT.defaultBlockState());
        }
        for (int x=-11;x<=11;x++) {
            for (int y=0;y<7;y++) {
                var trim=origin.offset(x,y,-6);
                if (Math.abs(x)%4==0) l.setBlockAndUpdate(trim,(y==6?Blocks.OCHRE_FROGLIGHT:Blocks.DARK_OAK_LOG).defaultBlockState());
                if (y==5 || y==0) l.setBlockAndUpdate(trim,Blocks.CHISELED_BOOKSHELF.defaultBlockState());
                if (y==1 || y==2 && Math.abs(x)%4==2) l.setBlockAndUpdate(trim,Blocks.AZALEA_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true));
            }
        }
        for(int x=-1;x<=1;x++) for(int i=0;i<3;i++)
            l.setBlockAndUpdate(origin.offset(x,i,10),Blocks.SPRUCE_PLANKS.defaultBlockState());
        dev.apoc.lib.attach.TravelPermit.grant(p,l.dimension(),100,(ResourceLocation)cabins.getField("ISSUER").get(null));
        p.teleportTo(l,origin.getX()-4.2,origin.getY()+.01,origin.getZ()+1,141,14);
        if (!Squads.orders(p).downtime().relaxed()) Squads.orders(p).downtime().toggle();
        musician(p,0);
        cast[0].moveTo(origin.getX()-5.5,origin.getY()+.02,origin.getZ()-.5);
        dev.apoc.companion.recruit.Hires.of(server).remember(cast[0],p.getUUID(),dev.apoc.companion.bond.Bond.Event.COMPANY,
                new dev.apoc.companion.bond.Disposition.Response(45,40,9,dev.apoc.companion.face.Face.CONTENT));
    }

    private static void musician(ServerPlayer p,int i) throws Exception {
        Artist a=CAST[i];
        var l=p.serverLevel();
        var at=origin.offset(a.x,0,a.z);
        MusicGameTests.place(l,at,a.block,a.face);
        if (i==1 || i==4) {
            var be=l.getBlockEntity(at);
            be.getClass().getMethod("setInstrument",ItemStack.class).invoke(be,new ItemStack(BuiltInRegistries.ITEM.get(star(i==1?"electric_bass":"hexen_violin"))));
            var s=l.getBlockState(at);
            var prop=s.getProperties().stream().filter(q->q.getName().equals("holds")).findFirst().orElseThrow();
            l.setBlockAndUpdate(at,set(s,prop,i==1?"electric_bass":"violin"));
        }
        if(a.bench!=null) MusicGameTests.place(l,i==0?at.north().east():at.north(),a.bench,S);
        var seat=Orchestra.find(l,at);
        if (seat==null || seat.kind().isEmpty()) throw new AssertionError("MUSIC station "+a+" "+seat);
        seats[i]=seat.seat();
        var c=cast[i]=ApocCompanion.COMPANION.get().create(l);
        c.setCharacter(ApocCompanion.id(a.role));
        c.moveTo(seat.feet().x,origin.getY()+.02,seat.feet().z-1.19,0,0);
        l.addFreshEntity(c);
        Recruiting.join(c,p.getUUID());
        c.setOutfit(Outfit.FIELD);
        c.setSatiety(100);
        c.setRelaxed(true);
    }

    private static <T extends Comparable<T>> net.minecraft.world.level.block.state.BlockState set(
            net.minecraft.world.level.block.state.BlockState s,net.minecraft.world.level.block.state.properties.Property<T> property,String instrument) {
        return s.setValue(property,property.getValue(instrument).orElseThrow());
    }

    private static void point(ServerPlayer p,int i) {
        var orders=Squads.orders(p);
        orders.select(cast[i].getUUID());
        var pos=seats[i];
        Squads.ping(p,Aim.block(pos.getCenter(),pos,Direction.UP,new Vec3(0,-1,0)));
        orders.select(null);
    }

    private static boolean achieved(ServerPlayer p) {
        return p.getAdvancements().getOrStartProgress(p.server.getAdvancements().get(ApocCompanion.id("girls_band"))).isDone();
    }
    private static void look(ServerPlayer p,int i,boolean reverse) {
        Vec3 at=i<7?cast[i].position().add(0,.91,.27):origin.getCenter().add(0,.35,-1.3);
        var views=reverse?ALT:VIEWS;
        var eye=i<7?at.add(views[i][0],.71,views[i][1]):origin.getCenter().add(0,0,10);
        var d=at.subtract(eye);
        double feet=origin.getY()+(i==7?3.02:.02);
        p.connection.teleport(eye.x,feet,eye.z,(float)Math.toDegrees(Math.atan2(-d.x,d.z)),
                (float)Math.toDegrees(Math.atan2(feet+1.62-at.y,d.horizontalDistance())));
    }

    private static void input(int tick) throws Exception {
        String ns="dev.starbloom.orchestra.music.";
        var kind=Class.forName(ns+"InstrumentKind").getField("FLUTE").get(null);
        var note=Class.forName(ns+"MusicPayloads$LiveNote").getConstructor(int.class,int.class,int.class);
        int pitch=60+(tick/12%2)*4;
        var data=List.of(note.newInstance(0,pitch,64),note.newInstance(380,pitch,0));
        var packet=Class.forName(ns+"MusicPayloads$HeldNotes").getConstructor(int.class,boolean.class,List.class)
                .newInstance(((Enum<?>)kind).ordinal(),false,data);
        PacketDistributor.sendToServer((CustomPacketPayload)packet);
    }

    private static void capture(Minecraft mc,String name) {
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"stage_"+name+".png",mc.getMainRenderTarget(),x->{});
    }
    private static void step(int n) {tick=0;phase=n;LogUtils.getLogger().info("MUSIC phase {}",n);}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) throws Exception {
        if (!"music".equals(System.getProperty("apoc.companion.scenes")))return;
        var mc=Minecraft.getInstance();
        if (++tick>(phase>=4?690:1850))throw new AssertionError("MUSIC timeout "+phase);
        if (phase==0) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility=false;mc.setScreen(new TitleScreen());
            } else if (mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
                mc.options.pauseOnLostFocus=false;
                mc.getWindow().setWindowed(1280,760);
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                CompanionScenes.createWorld();step(1);
            }
            return;
        }
        if(phase==9 || mc.getSingleplayerServer()==null || mc.player==null)return;
        if(pending!=null) {
            if(!pending.isDone())return;
            pending.join(); pending=null;
        }
        var server=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        if(phase==1 && mc.screen==null && tick>60) {
            pending=CompletableFuture.runAsync(()->{
                try {cabin(server.getPlayerList().getPlayer(id));}
                catch(Exception ex){throw new IllegalStateException(ex);}
            },server);
            mc.options.hideGui=true;step(2);return;
        }
        if(phase==2 && tick%10==0) {
            var auto=CompletableFuture.supplyAsync(()->{
                var c=cast[0];var p=server.getPlayerList().getPlayer(id);
                if (tick%120==0 && !c.together().music().active()) c.together().room().stop(c.level().getGameTime(),1);
                if(tick%60==0)LogUtils.getLogger().info("MUSIC idle {} dest={} {} {} {} {}",c.position(),c.together().music().destination(),c.body().job().kind(),c.together().music().active(),c.togetherPose(),c.getVehicle());
                return c.together().music().recentlyPlayed(p.level().getGameTime());
            },server).join();
            if(auto) {LogUtils.getLogger().info("MUSIC automatic solo");step(3);}
        } else if(phase==3 && tick==21) {
            capture(mc,"solo");
            pending=CompletableFuture.runAsync(()->{
                var p=server.getPlayerList().getPlayer(id);
                p.connection.teleport(origin.getX()+.5,origin.getY()+.02,origin.getZ()+5.5,180,12);
                point(p,0);
                try {for(int i=1;i<7;i++)musician(p,i);}
                catch(Exception ex){throw new IllegalStateException(ex);}
            },server);
            step(4);
        } else if(phase==4 && tick>38 && tick%10==0) {
            var count=CompletableFuture.supplyAsync(()->{
                var p=server.getPlayerList().getPlayer(id);
                int n=0;
                for(int i=0;i<7;i++) {
                    var c=cast[i];
                    if (c.together().music().seated())n++;
                    else if(!c.together().music().active())point(p,i);
                    if(tick%80==0 && !c.isPassenger())LogUtils.getLogger().info("MUSIC {} at {} dest {} seat={} active={} job={}",CAST[i].role,c.position(),c.together().music().destination(),seats[i],c.together().music().active(),c.body().job().kind());
                }
                if(achieved(p))throw new AssertionError("MUSIC idle badge");
                if(n==7) p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(BuiltInRegistries.ITEM.get(star("hexen_flute"))));
                return n;
            },server).join();
            if(count==7){
                pending=CompletableFuture.runAsync(()->{
                    var p=server.getPlayerList().getPlayer(id);
                    for(int i=4;i<7;i++) point(p,i);
                },server);
                LogUtils.getLogger().info("MUSIC all seven stationed");
                step(10);
            }
        } else if (phase==10 || phase==11 || phase==12) {
            if(tick%12==0) input(tick);
            if(tick%10!=0 || tick<65)return;
            int expected=phase==10?4:phase==11?5:7;
            boolean complete=CompletableFuture.supplyAsync(()->{
                var p=server.getPlayerList().getPlayer(id);
                for(int i=0;i<expected;i++) {
                    var music=cast[i].together().music();
                    if(!music.active()) point(p,i);
                    if(!music.recentlyPlayed(p.level().getGameTime())) return false;
                }
                if(expected==4 && achieved(p)) throw new AssertionError("MUSIC award with only four");
                if(expected==5 && !achieved(p))return false;
                LogUtils.getLogger().info("MUSIC confirmed {} parts, badge={}",expected,achieved(p));
                if(expected==4)point(p,4);
                if(expected==5){point(p,5);point(p,6);}
                return true;
            },server).join();
            if(complete) step(phase==12?5:phase+1);
        } else if(phase==5) {
            if (tick%12==0) input(tick);
            int at=tick%60;
            if (at==1 || at==39 && shot<7) {
                int current=shot;
                server.execute(()->look(server.getPlayerList().getPlayer(id),current,at==39));
            }
            if (at>=10 && at<=36 && at%2==0) {
                String label=shot==7?"band":CAST[shot].role;
                if (at==24) capture(mc,label);
                else capture(mc,label+"_"+at);
            }
            if (at==55 && shot<7) capture(mc,CAST[shot].role+"_alt");
            if (tick%3==0) {
                var bank=Class.forName("dev.starbloom.orchestra.client.music.VoiceBank");
                var recent=bank.getMethod("recentlyPlayed",BlockPos.class);
                for(int i=0;i<7;i++) {
                    var source=Orchestra.find(mc.level,seats[i]);
                    if(source!=null && (boolean)recent.invoke(null,source.source())) heard|=1<<i;
                }
            }
            if (at==59 && ++shot==8) {
                LogUtils.getLogger().info("MUSIC client voices {}",heard);
                if(heard!=127) throw new AssertionError("MUSIC missing client voices "+heard);
                pending=CompletableFuture.runAsync(()->{
                    var p=server.getPlayerList().getPlayer(id);
                    for (var c:cast) {
                        if(!c.together().music().recentlyPlayed(p.level().getGameTime()))throw new AssertionError("MUSIC missed "+c.character());
                    }
                    if(!achieved(p))throw new AssertionError("MUSIC no award");
                    for (var c:cast) if (!dev.apoc.companion.recruit.Hires.of(server).bond(id,c.getUUID())
                            .memories().containsKey(dev.apoc.companion.bond.Bond.Event.MUSIC))
                        throw new AssertionError("MUSIC no memory "+c.character());
                    LogUtils.getLogger().info("MUSIC live notes and advancement OK");
                    Squads.orders(p).downtime().toggle();
                },server);
                step(6);
            }
        } else if (phase==6 && tick>16) {
            for(var c:cast) if(c.isPassenger())throw new AssertionError("MUSIC leaked seat");
            LogUtils.getLogger().info("MUSIC PASS");
            step(9);mc.stop();
        }
    }
}
