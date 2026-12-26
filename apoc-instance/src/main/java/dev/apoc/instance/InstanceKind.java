package dev.apoc.instance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.data.Condition;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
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
 * @param solo         whether only the one who has it opened may go in, not their squad
 * @param respawn      whether whoever dies in it comes back in it, by the nearest deploy point that is on, or the gate
 * @param story        what happens in it, step by step
 * @param requires     what has to hold for whoever has one opened, as they do; not of one that is open
 */
public record InstanceKind(Component name, ResourceKey<StructureTemplatePool> building, Setting setting, int tier, int mostPlayers, List<Entrance> entrances,
                           String gate, List<DeployPoint> deployPoints, List<String> extracts, int emptyMinutes,
                           boolean solo, boolean respawn, Optional<ResourceLocation> story,
                           List<Need> requires) {
    /** @param at the marker it stands at */
    public record DeployPoint(String at, Component name) {
        static final Codec<DeployPoint> CODEC = Strict.of(RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(DeployPoint::at),
                ComponentSerialization.CODEC.fieldOf("name").forGetter(DeployPoint::name)
        ).apply(i, DeployPoint::new)));
    }

    /** @param otherwise what they are told if {@code condition} does not hold */
    public record Need(Condition condition, Component otherwise) {
        static final Codec<Need> CODEC = Strict.of(RecordCodecBuilder.mapCodec(i -> i.group(
                Condition.CODEC.fieldOf("condition").forGetter(Need::condition),
                ComponentSerialization.CODEC.fieldOf("else").forGetter(Need::otherwise)
        ).apply(i, Need::new)));
    }

    public static final Codec<InstanceKind> CODEC = Strict.of(RecordCodecBuilder.mapCodec(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(InstanceKind::name),
            ResourceKey.codec(Registries.TEMPLATE_POOL).fieldOf("building").forGetter(InstanceKind::building),
            Setting.CODEC.fieldOf("setting").forGetter(InstanceKind::setting),
            Codec.intRange(1, 5).fieldOf("tier").forGetter(InstanceKind::tier),
            Codec.intRange(1, 64).optionalFieldOf("most_players", 6).forGetter(InstanceKind::mostPlayers),
            Entrance.CODEC.listOf().optionalFieldOf("entrances", List.of()).forGetter(InstanceKind::entrances),
            Codec.STRING.fieldOf("gate").forGetter(InstanceKind::gate),
            DeployPoint.CODEC.listOf().optionalFieldOf("deploy_points", List.of()).forGetter(InstanceKind::deployPoints),
            Codec.STRING.listOf().optionalFieldOf("extracts", List.of()).forGetter(InstanceKind::extracts),
            Codec.intRange(1, 24 * 60).optionalFieldOf("empty_minutes", 15).forGetter(InstanceKind::emptyMinutes),
            Codec.BOOL.optionalFieldOf("solo", false).forGetter(InstanceKind::solo),
            Codec.BOOL.optionalFieldOf("respawn_inside", false).forGetter(InstanceKind::respawn),
            ResourceLocation.CODEC.optionalFieldOf("story").forGetter(InstanceKind::story),
            Need.CODEC.listOf().optionalFieldOf("requires", List.of()).forGetter(InstanceKind::requires)
    ).apply(i, InstanceKind::new)));

    /** The names of all the markers it goes by, the gate first. */
    public List<String> marked() {
        return Stream.of(Stream.of(gate), deployPoints.stream().map(DeployPoint::at), extracts.stream()).flatMap(s -> s).toList();
    }
}
