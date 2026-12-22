package dev.apoc.trade.insurance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.trade.ApocTrade;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * On a thing: it was insured ({@link Insurance}). It says nothing any more once that policy has ended; the thing keeps it
 * until it is insured again.
 *
 * @param owner  who insured it
 * @param period which of his policies covers it ({@link Insurance#period})
 * @param chance how likely it comes back, from 0 to 1
 */
public record Insured(UUID owner, int period, double chance) {
    public static final Codec<Insured> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Insured::owner),
            Codec.INT.fieldOf("period").forGetter(Insured::period),
            Codec.doubleRange(0, 1).fieldOf("chance").forGetter(Insured::chance)
    ).apply(i, Insured::new));
    public static final StreamCodec<ByteBuf, Insured> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Insured::owner, ByteBufCodecs.VAR_INT, Insured::period, ByteBufCodecs.DOUBLE, Insured::chance, Insured::new);

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocTrade.MODID);
    public static final Supplier<DataComponentType<Insured>> TYPE = COMPONENTS.registerComponentType("insured",
            b -> b.persistent(CODEC).networkSynchronized(STREAM_CODEC));

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    /** Whether it is {@code player}'s policy number {@code period}. */
    public boolean covers(UUID player, int period) {
        return owner.equals(player) && this.period == period;
    }
}
