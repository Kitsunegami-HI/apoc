package dev.apoc.skills;

import dev.apoc.lib.event.SortieEvent;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** What the world tells of players' skills: the data as it is read, sorties begun and over; and what their clients are told. */
@EventBusSubscriber(modid = ApocSkills.MODID)
public final class Sync {
    /** How often a client is told what changed (a level gained, at once), in ticks. */
    private static final int EVERY = 20;

    private Sync() {}

    /** How players learn each skill. */
    record Courses(Map<ResourceLocation, Course> courses) implements CustomPacketPayload {
        static final Type<Courses> TYPE = new Type<>(ApocSkills.id("courses"));
        static final StreamCodec<RegistryFriendlyByteBuf, Courses> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, Course.STREAM_CODEC), Courses::courses, Courses::new);

        @Override
        public Type<Courses> type() {
            return TYPE;
        }
    }

    /** What the player has practised. */
    record Done(Map<ResourceLocation, Double> done) implements CustomPacketPayload {
        static final Type<Done> TYPE = new Type<>(ApocSkills.id("done"));
        static final StreamCodec<RegistryFriendlyByteBuf, Done> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE), Done::done, Done::new);

        @Override
        public Type<Done> type() {
            return TYPE;
        }
    }

    private static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload.type())) PacketDistributor.sendToPlayer(player, payload);
    }

    static void done(ServerPlayer player) {
        Practice practice = player.getData(Practice.TYPE);
        practice.changed = false;
        send(player, new Done(new HashMap<>(practice.done)));
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(Skill.LOADER);
    }

    /** On joining too. */
    @SubscribeEvent
    static void data(OnDatapackSyncEvent event) {
        Courses courses = new Courses(new HashMap<>(Skill.courses(true)));
        event.getRelevantPlayers().forEach(player -> {
            send(player, courses);
            done(player);
        });
    }

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % EVERY == 0 && player.hasData(Practice.TYPE)
                && player.getData(Practice.TYPE).changed) done(player);
    }

    @SubscribeEvent
    static void out(SortieEvent.Start event) {
        event.player().getData(Practice.TYPE).sortie = event.sortieId();
    }

    @SubscribeEvent
    static void back(SortieEvent.Extract event) {
        event.player().getData(Practice.TYPE).sortie = null;
    }

    @SubscribeEvent
    static void back(SortieEvent.Fail event) {
        event.player().getData(Practice.TYPE).sortie = null;
    }
}
