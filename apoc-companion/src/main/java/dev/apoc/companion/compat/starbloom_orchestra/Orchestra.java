package dev.apoc.companion.compat.starbloom_orchestra;

import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** Optional public performer API. No music classes are needed to load companions or run a plain server. */
public final class Orchestra {
    private Orchestra() {}
    private static final String PREFIX="dev.starbloom.orchestra.music.";
    private record Access(Method find,Method source,Method recent,Method ensemble,Method strike,Method backing,Method available,
                          Method seat,Method origin,Method feet,Method facing,Method kind,Method bench,Method occupant,Method take) {
        static Access bind() {
            if (!ModList.get().isLoaded("starbloom_orchestra")) return null;
            try {
                var api=Class.forName(PREFIX+"PerformerAccess");
                var find=api.getMethod("find",Level.class,BlockPos.class);
                var station=find.getReturnType();
                return new Access(find,api.getMethod("source",LivingEntity.class),api.getMethod("recentKey",ServerPlayer.class),
                        api.getMethod("ensemble",LivingEntity.class),api.getMethod("strike",Mob.class,ServerPlayer.class,int.class,int.class,int.class),
                        api.getMethod("backing",ServerPlayer.class,BlockPos.class),
                        api.getMethod("available",ServerLevel.class,BlockPos.class),station.getMethod("seat"),
                        station.getMethod("source"),station.getMethod("feet"),station.getMethod("facing"),station.getMethod("kind"),
                        station.getMethod("bench"),station.getMethod("occupant",Level.class),station.getMethod("take",Mob.class));
            } catch (ReflectiveOperationException | LinkageError ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Starbloom performer API unavailable. Music orders disabled.",ex);
                return null;
            }
        }
    }
    private static final Access API=Access.bind();
    public static boolean loaded() { return API!=null; }
    private static boolean warned;
    static Object call(Method method,Object receiver,Object... args) {
        try { return method.invoke(receiver,args); }
        catch (ReflectiveOperationException | LinkageError | IllegalArgumentException ex) {
            if (!warned) {
                warned=true;
                com.mojang.logging.LogUtils.getLogger().warn("Starbloom could not resolve the performer",ex);
            }
            return null;
        }
    }

    public record Station(BlockPos seat,BlockPos source,Vec3 feet,Direction facing,String kind,boolean bench,Object handle) {
        public boolean taken(Level level) { return call(API.occupant,handle,level)!=null; }
        public boolean take(Mob who) { return Boolean.TRUE.equals(call(API.take,handle,who)); }
        public boolean backing(ServerPlayer p) { return Boolean.TRUE.equals(call(API.backing,null,p,source)); }
        public boolean solo(ServerLevel level) { return !kind.isEmpty() && Boolean.TRUE.equals(call(API.available,null,level,source)); }
        public boolean conflicts(Station s) {
            return s!=null && (seat.equals(s.seat) || source.equals(s.source) || feet.distanceToSqr(s.feet)<.32);
        }
    }

    public static Station find(Level l,BlockPos hit) {
        if (API==null || hit==null || !l.hasChunkAt(hit)) return null;
        var s=call(API.find,null,l,hit);
        if (s==null) return null;
        if (call(API.seat,s) instanceof BlockPos pos && call(API.origin,s) instanceof BlockPos main
                && call(API.feet,s) instanceof Vec3 feet && call(API.facing,s) instanceof Direction dir
                && call(API.kind,s) instanceof String kind && call(API.bench,s) instanceof Boolean bench)
            return new Station(pos,main,feet,dir,kind,bench,s);
        return null;
    }
    public static BlockPos source(LivingEntity e) {
        return API==null || !e.isPassenger()?null:(BlockPos)call(API.source,null,e);
    }
    public static UUID ensemble(LivingEntity e) { return API==null?null:(UUID)call(API.ensemble,null,e); }
    public static int key(ServerPlayer p) { return API!=null && call(API.recent,null,p) instanceof Integer key?key:-1; }
    public static boolean backing(ServerPlayer p,Mob c) {
        var pos=source(c);
        return pos!=null && Boolean.TRUE.equals(call(API.backing,null,p,pos));
    }
    public static boolean note(Mob c,ServerPlayer lead,int pitch,int velocity,int length) {
        return API!=null && Boolean.TRUE.equals(call(API.strike,null,c,lead,pitch,velocity,length));
    }
}
