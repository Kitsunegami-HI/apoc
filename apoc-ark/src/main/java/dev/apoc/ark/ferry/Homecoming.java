package dev.apoc.ark.ferry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.ark.ApocArk;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.event.SortieEvent;
import io.netty.buffer.ByteBuf;
import java.util.function.Supplier;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The end of a story that closes with an extraction, as the prologue does: the screen goes black as the ferry leaves, who made
 * the game is told, the ferry is seen flying home over the clouds to the ark, and the name of the game stands over it; then one
 * is in the arrivals hall. The client draws all of it ({@code client/ferry/HomecomingScreen}); the player is there already.
 *
 * <p>A story has it coming by {@code {"type": "apoc_ark:homecoming"}}: the next time the player extracts, whenever that is, it
 * plays, once. {@code /apoc_ark homecoming} plays it at once.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Homecoming {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocArk.MODID);
    private static final DeferredRegister<MapCodec<? extends Reward>> REWARDS = DeferredRegister.create(ApocRegistries.REWARD_TYPE, ApocArk.MODID);
    /** On players: that their next extraction ends so. */
    private static final Supplier<AttachmentType<Boolean>> DUE = ATTACHMENTS.register("homecoming",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL, due -> due).copyOnDeath().build());

    static {
        REWARDS.register("homecoming", () -> Coming.CODEC);
    }

    private Homecoming() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        REWARDS.register(modBus);
    }

    /** {@code apoc_ark:homecoming}: the player's next extraction ends so. */
    public record Coming() implements Reward {
        static final MapCodec<Coming> CODEC = MapCodec.unit(new Coming());

        @Override
        public MapCodec<Coming> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            player.setData(DUE, true);
        }
    }

    /** Whether {@code player}'s next extraction ends so. */
    public static boolean due(ServerPlayer player) {
        return player.getData(DUE);
    }

    /** Plays it to {@code player}, who is about to change dimension, or ({@code now}) stays. False if their client has it not. */
    public static boolean play(ServerPlayer player, boolean now) {
        Show show = new Show(now);
        if (player.connection == null || !player.connection.hasChannel(show)) return false;
        PacketDistributor.sendToPlayer(player, show);
        return true;
    }

    /** Told before they are sent home, so that their client is ready for it when they get there. */
    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        ServerPlayer player = event.player();
        if (!due(player)) return;
        player.removeData(DUE);
        play(player, false);
    }

    /** @param now whether it begins at once; else once the next dimension is there */
    public record Show(boolean now) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ApocArk.id("homecoming"));
        public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = ByteBufCodecs.BOOL.map(Show::new, Show::now);

        @Override
        public Type<Show> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("homecoming-1").playToClient(Show.TYPE, Show.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ferry.HomecomingScreen.play(p.now())));
    }
}
