package dev.apoc.trade.commission;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.trade.TradeClock;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;

/**
 * Commissions that take turns: {@code data/<namespace>/apoc_trade/commission_pool/<path>.json}. Which are in it is said
 * by each ({@link Offer}).
 *
 * <pre>{@code
 * {"name": "Daily order", "slots": 3, "every": "day", "anywhere": true, "expires": true}
 * }</pre>
 *
 * Each player draws {@code slots} of those open to them, and has these until the next draw: one done leaves its place
 * empty, but a place there was nothing for is filled as soon as there is. A new draw comes {@code every}
 * <ul>
 *   <li>{@code "day"}: at the server's midnight;</li>
 *   <li>{@code {"hours": 6}}: so many hours of real time;</li>
 *   <li>{@code "map"}: when the ark moors elsewhere, or the map under it refreshes (its region's epoch); daily without an ark.</li>
 * </ul>
 * With {@code anywhere} there is one draw for all merchants, each of whom shows and takes them; without, each faction's
 * merchants draw {@code slots} of its own. With {@code expires} those taken on and not done go with the draw; without,
 * they stay until done or given up. {@code name}, optional, is what sort they are said to be.
 */
public record Pool(Optional<Component> name, int slots, Every every, boolean anywhere, boolean expires) {
    /** When there is a new draw. */
    public sealed interface Every {
        Codec<Every> CODEC = Codec.either(Named.CODEC, Hours.CODEC).xmap(e -> e.map(n -> n, h -> h),
                e -> e instanceof Named n ? Either.left(n) : Either.right((Hours) e));

        /** Which draw it is now: another word, another draw. */
        String now(MinecraftServer server);
    }

    public enum Named implements Every, StringRepresentable {
        DAY("day") {
            @Override
            public String now(MinecraftServer server) {
                return "day " + TradeClock.day();
            }
        },
        MAP("map") {
            @Override
            public String now(MinecraftServer server) {
                GlobalPos at = ArkQuery.get().anchorage(server).orElse(null);
                ServerLevel surface = at == null ? null : server.getLevel(at.dimension());
                if (surface == null) return DAY.now(server);
                return "map " + at.dimension().location() + " " + at.pos().getX() + " " + at.pos().getZ() + " " + RegionQuery.get().at(surface, at.pos()).epoch();
            }
        };

        static final Codec<Named> CODEC = StringRepresentable.fromEnum(Named::values);
        private final String name;

        Named(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public record Hours(int hours) implements Every {
        static final Codec<Hours> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("hours").forGetter(Hours::hours)
        ).apply(i, Hours::new));

        @Override
        public String now(MinecraftServer server) {
            return hours + " hours " + TradeClock.period(hours * 3_600_000L);
        }
    }

    public static final Codec<Pool> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(Pool::name),
            ExtraCodecs.POSITIVE_INT.fieldOf("slots").forGetter(Pool::slots),
            Every.CODEC.fieldOf("every").forGetter(Pool::every),
            Codec.BOOL.optionalFieldOf("anywhere", false).forGetter(Pool::anywhere),
            Codec.BOOL.optionalFieldOf("expires", false).forGetter(Pool::expires)
    ).apply(i, Pool::new));

    public static final CodecJsonLoader<Pool> LOADER = new CodecJsonLoader<>("apoc_trade/commission_pool", CODEC) {};
}
