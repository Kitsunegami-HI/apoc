package dev.apoc.medical.net;

import dev.apoc.lib.service.SquadView;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.downed.Rescue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Where a player's downed squad mates are (design doc: the squad's HUD shows where the downed are), for the HUD to point
 * at them however far off they are. Squad mates by the lib's {@link SquadView} (apoc-raid's squads; without it,
 * scoreboard teams), in the same dimension. Sent every half second while there are any, and once more, empty, when
 * there are none left.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public record DownedAllies(List<Ally> allies) implements CustomPacketPayload {
    public static final Type<DownedAllies> TYPE = new Type<>(ApocMedical.id("downed_allies"));
    static final int INTERVAL = 10;

    /** One downed squad mate: who, where, seconds left before they bleed out, and how far along a rescue is (0–1). */
    public record Ally(String name, double x, double y, double z, int secondsLeft, float rescue) {
        static final StreamCodec<RegistryFriendlyByteBuf, Ally> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Ally::name,
                ByteBufCodecs.DOUBLE, Ally::x,
                ByteBufCodecs.DOUBLE, Ally::y,
                ByteBufCodecs.DOUBLE, Ally::z,
                ByteBufCodecs.VAR_INT, Ally::secondsLeft,
                ByteBufCodecs.FLOAT, Ally::rescue,
                Ally::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, DownedAllies> STREAM_CODEC = StreamCodec.composite(
            Ally.STREAM_CODEC.apply(ByteBufCodecs.list()), DownedAllies::allies,
            DownedAllies::new);

    private static final Map<ServerPlayer, Boolean> HAD = Collections.synchronizedMap(new WeakHashMap<>());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** {@code player}'s downed squad mates in their dimension, the player left out. */
    public static DownedAllies of(ServerPlayer player) {
        List<Ally> allies = new ArrayList<>();
        for (ServerPlayer mate : SquadView.get().onlineSquad(player)) {
            if (mate == player || mate.level() != player.level() || mate.isDeadOrDying()) continue;
            Body body = Bodies.peek(mate);
            if (body == null || !body.downed()) continue;
            allies.add(new Ally(mate.getScoreboardName(), mate.getX(), mate.getY(), mate.getZ(),
                    (body.downedTicks() + 19) / 20, Rescue.progress(mate)));
        }
        return new DownedAllies(List.copyOf(allies));
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % INTERVAL != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            DownedAllies allies = of(player);
            boolean any = !allies.allies().isEmpty();
            if ((any || Boolean.TRUE.equals(HAD.get(player))) && BodySync.sendTo(player, allies)) HAD.put(player, any);
        }
    }
}
