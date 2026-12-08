package dev.apoc.lib.attach;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;

/**
 * Where an entity came from. apoc-raid's spawn gate lets each one in by it and charges summons and conversions to the
 * budget of the monster they came from; reclaiming and audits read it too. Whoever spawns or lets an entity in marks
 * it; the mark stays with the entity through saves.
 *
 * @param kind   how it came
 * @param cause  who marked it (such as {@code apoc_raid:director} or {@code logos:summon}), if known
 * @param parent the entity it came from or belongs to: the summoner, the mob it converted from, the owning player
 */
public record SpawnOrigin(Kind kind, Optional<ResourceLocation> cause, Optional<UUID> parent) {
    public static final SpawnOrigin UNKNOWN = new SpawnOrigin(Kind.UNKNOWN, Optional.empty(), Optional.empty());
    public static final Codec<SpawnOrigin> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kind.CODEC.fieldOf("kind").forGetter(SpawnOrigin::kind),
            ResourceLocation.CODEC.optionalFieldOf("cause").forGetter(SpawnOrigin::cause),
            UUIDUtil.CODEC.optionalFieldOf("parent").forGetter(SpawnOrigin::parent)
    ).apply(i, SpawnOrigin::new));

    public static SpawnOrigin of(Kind kind, ResourceLocation cause) {
        return new SpawnOrigin(kind, Optional.of(cause), Optional.empty());
    }

    public static SpawnOrigin of(Kind kind, ResourceLocation cause, UUID parent) {
        return new SpawnOrigin(kind, Optional.of(cause), Optional.of(parent));
    }

    public static SpawnOrigin get(Entity entity) {
        return entity.getData(ApocAttachments.SPAWN_ORIGIN);
    }

    public static void mark(Entity entity, SpawnOrigin origin) {
        entity.setData(ApocAttachments.SPAWN_ORIGIN, origin);
    }

    public static boolean marked(Entity entity) {
        return entity.hasData(ApocAttachments.SPAWN_ORIGIN) && get(entity).kind() != Kind.UNKNOWN;
    }

    public enum Kind implements StringRepresentable {
        /** Not marked by anyone. */
        UNKNOWN("unknown"),
        /** Vanilla natural spawning. */
        NATURAL("natural"),
        /** Placed with a structure as it generated. */
        STRUCTURE("structure"),
        /** A spawner block. */
        SPAWNER("spawner"),
        /** apoc-raid's director, by its budget. */
        DIRECTOR("director"),
        /** Summoned or split off by another entity ({@code parent}). */
        SUMMONED("summoned"),
        /** Turned from another entity ({@code parent}): a zombie villager, a drowned. */
        CONVERTED("converted"),
        /** On the player's side ({@code parent} is the player): a familiar, a maid, a pet. */
        PLAYER("player"),
        /** A command, a function, a creative spawn egg. */
        COMMAND("command");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
