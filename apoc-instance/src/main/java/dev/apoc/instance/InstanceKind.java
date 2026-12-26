package dev.apoc.instance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.world.Setting;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * What an instance is, as data: {@code data/<namespace>/apoc_instance/instance/<name>.json} (docs/instance-content.md).
 * Places in it go by the names of the building's markers.
 *
 * @param building     the template pool its first piece is from; the jigsaws lead on from there
 * @param setting      which of the two dimensions it stands in
 * @param tier         1 to 5: how good what is found in it is
 * @param mostPlayers  how many may be in it at a time
 * @param gate         where one comes in
 * @param deployPoints where else one can come in, once it has been switched on
 * @param extracts     where one extracts
 * @param emptyMinutes how long it stands with nobody alive in it
 */
public record InstanceKind(Component name, ResourceKey<StructureTemplatePool> building, Setting setting, int tier, int mostPlayers, List<Entrance> entrances,
                           String gate, List<DeployPoint> deployPoints, List<String> extracts, int emptyMinutes) {
    /** @param at the marker it stands at */
    public record DeployPoint(String at, Component name) {
        static final Codec<DeployPoint> CODEC = strict(RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(DeployPoint::at),
                ComponentSerialization.CODEC.fieldOf("name").forGetter(DeployPoint::name)
        ).apply(i, DeployPoint::new)));
    }

    public static final Codec<InstanceKind> CODEC = strict(RecordCodecBuilder.mapCodec(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(InstanceKind::name),
            ResourceKey.codec(Registries.TEMPLATE_POOL).fieldOf("building").forGetter(InstanceKind::building),
            Setting.CODEC.fieldOf("setting").forGetter(InstanceKind::setting),
            Codec.intRange(1, 5).fieldOf("tier").forGetter(InstanceKind::tier),
            Codec.intRange(1, 64).optionalFieldOf("most_players", 6).forGetter(InstanceKind::mostPlayers),
            Entrance.CODEC.listOf().optionalFieldOf("entrances", List.of()).forGetter(InstanceKind::entrances),
            Codec.STRING.fieldOf("gate").forGetter(InstanceKind::gate),
            DeployPoint.CODEC.listOf().optionalFieldOf("deploy_points", List.of()).forGetter(InstanceKind::deployPoints),
            Codec.STRING.listOf().optionalFieldOf("extracts", List.of()).forGetter(InstanceKind::extracts),
            Codec.intRange(1, 24 * 60).optionalFieldOf("empty_minutes", 15).forGetter(InstanceKind::emptyMinutes)
    ).apply(i, InstanceKind::new)));

    /** The names of all the markers it goes by, the gate first. */
    public List<String> marked() {
        return Stream.of(Stream.of(gate), deployPoints.stream().map(DeployPoint::at), extracts.stream()).flatMap(s -> s).toList();
    }

    /** {@code codec}, but a field it does not know is an error: a misspelt one would otherwise go unnoticed. NeoForge's own are let be. */
    private static <A> Codec<A> strict(MapCodec<A> codec) {
        return Codec.of(codec.encoder(), new Decoder<>() {
            @Override
            public <T> DataResult<com.mojang.datafixers.util.Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                Set<T> known = codec.keys(ops).collect(Collectors.toSet());
                String unknown = ops.getMapValues(input).result().orElseGet(Stream::empty).map(com.mojang.datafixers.util.Pair::getFirst)
                        .filter(key -> !known.contains(key)).map(key -> ops.getStringValue(key).result().orElse("?"))
                        .filter(key -> !key.startsWith("neoforge:")).collect(Collectors.joining(", "));
                if (!unknown.isEmpty()) return DataResult.error(() -> "no such field: " + unknown);
                return codec.codec().decode(ops, input);
            }
        });
    }
}
