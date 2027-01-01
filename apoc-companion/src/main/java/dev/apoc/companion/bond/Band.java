package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.compat.starbloom_orchestra.Orchestra;
import dev.apoc.companion.squad.Squads;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A downbeat belongs to the leader, never to a world or to an instrument type. */
@EventBusSubscriber(modid=ApocCompanion.MODID)
public final class Band {
    private Band() {}
    private static final Map<ServerPlayer,Beat> LIVE=new WeakHashMap<>();
    record Beat(long start,int key) {}
    static Beat rhythm(ServerPlayer owner,long now) {
        int pitch=Orchestra.key(owner);
        if (pitch<0) {
            LIVE.remove(owner);
            return null;
        }
        return LIVE.computeIfAbsent(owner,p->new Beat(now+3,pitch));
    }

    private static final Map<ServerPlayer,SetList> PLAYING=new WeakHashMap<>();
    static final class SetList {
        private Object group;
        private long since;
        private final java.util.Map<UUID,Long> joined=new java.util.HashMap<>();

        boolean enough(Object song,java.util.Set<UUID> members,long now) {
            if (!song.equals(group) || now<since) {
                joined.clear();
                group=song;
                since=now;
            }
            joined.keySet().retainAll(members);
            for (var id:members) joined.putIfAbsent(id,now);
            return now-since>=20 && joined.values().stream().filter(start->now-start>=20).count()>=5;
        }
    }

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !Orchestra.loaded() || p.tickCount%5!=0) return;
        long now=p.level().getGameTime();
        if (!p.isAlive() || p.isSpectator() || !Squads.orders(p).downtime().relaxed()
                || Squads.orders(p).engagement().quiet()) {
            LIVE.remove(p);
            PLAYING.remove(p);
            return;
        }
        UUID concert=Orchestra.ensemble(p);
        var beat=rhythm(p,now);
        if (concert==null && beat==null) {
            PLAYING.remove(p);
            return;
        }
        var badge=p.server.getAdvancements().get(ApocCompanion.id("girls_band"));
        var members=new HashSet<UUID>();
        for (var entity:Squads.recipients(p)) {
            if (!(entity instanceof CompanionEntity c) || c.reserve() || !p.getUUID().equals(c.getOwnerUUID())
                    || c.distanceToSqr(p)>32*32 || !c.isAlive() || c.downed() || c.limp() || !c.isPassenger()) continue;
            boolean shared=concert!=null && concert.equals(Orchestra.ensemble(c));
            var music=c.together().music();
            if (shared || music.backing(beat,now) && (concert==null || Orchestra.backing(p,c))) {
                members.add(c.getUUID());
                if (music.seated()) music.share(p,concert==null?beat:concert,now);
            } else music.pause();
        }
        if (badge==null || p.getAdvancements().getOrStartProgress(badge).isDone()) return;
        var list=PLAYING.computeIfAbsent(p,key->new SetList());
        if (list.enough(concert==null?beat:concert,members,now)) {
            PLAYING.remove(p);
            p.getAdvancements().award(badge,"play_together");
        }
    }
}
