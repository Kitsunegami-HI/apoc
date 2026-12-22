package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.LockQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a cloud that is torn lets go of somebody, one in the open and one in a bottle alike: somewhere near more often
 * than not, or else anywhere the ark sets people down. There is ground there and room to stand; whether it is safe
 * nobody asks. Never in the room behind a lock, which is worth a key, and never in another level.
 *
 * @param near   how often it is somewhere near, 0–1
 * @param from   near: at least so far off, in blocks along the ground
 * @param to     near: at most so far
 * @param height near: up or down by so much at most; further off, over or under the ground there
 * @param far    further off: within this of the ark's anchorage each way along x and z, as the ark's own landing area is
 *               ({@code [ark] landingRadius}, which the lib does not tell); of where they were, with no ark over this level
 */
public record Adrift(float near, float from, float to, int height, int far) {
    public static final MapCodec<Adrift> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 1).optionalFieldOf("near", 0.85f).forGetter(Adrift::near),
            Codec.floatRange(0, 256).optionalFieldOf("from", 8f).forGetter(Adrift::from),
            Codec.floatRange(1, 256).optionalFieldOf("to", 48f).forGetter(Adrift::to),
            Codec.intRange(0, 128).optionalFieldOf("height", 16).forGetter(Adrift::height),
            Codec.intRange(1, 4096).optionalFieldOf("far", 256).forGetter(Adrift::far)
    ).apply(i, Adrift::new));
    /** Heard where they come out. */
    public static final ResourceLocation LETS_GO = ApocAnomaly.id("torn_cloud.lets_go");
    /** Places looked at: near; far off, where each is a chunk to be loaded; and in each of those. */
    private static final int NEAR_TRIES = 32, FAR_TRIES = 4, IN_A_CHUNK = 8;

    /** Takes {@code who} there, whoever they carry with them. Whether there was anywhere. */
    public boolean send(ServerLevel level, Entity who) {
        Optional<Vec3> to = place(level, who);
        to.ifPresent(at -> {
            Passage.take(level, who, at, level.getRandom().nextFloat() * 360);
            Vec3 middle = at.add(0, who.getBbHeight() / 2, 0);
            level.sendParticles(ParticleTypes.SQUID_INK, middle.x, middle.y, middle.z, 24, 0.3, 0.5, 0.3, 0.06);
            SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(LETS_GO);
            if (sound != null) level.playSound(null, middle.x, middle.y, middle.z, sound, SoundSource.AMBIENT, 1, 0.95f + level.getRandom().nextFloat() * 0.1f);
        });
        return to.isPresent();
    }

    /** Where to, this time; empty if there is nowhere. */
    public Optional<Vec3> place(ServerLevel level, Entity who) {
        boolean close = level.getRandom().nextFloat() < near;
        Optional<Vec3> first = close ? nearby(level, who) : anywhere(level, who);
        return first.isPresent() ? first : close ? anywhere(level, who) : nearby(level, who);
    }

    private Optional<Vec3> nearby(ServerLevel level, Entity who) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < NEAR_TRIES; i++) {
            // Any place as likely as another: by the area, not the distance.
            double out = Math.sqrt(Mth.lerp(random.nextDouble(), from * from, to * to)), way = random.nextDouble() * Math.TAU;
            int x = Mth.floor(who.getX() + Math.cos(way) * out), z = Mth.floor(who.getZ() + Math.sin(way) * out);
            if (!level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) continue;
            Optional<Vec3> at = stand(level, who, x, z, who.getBlockY());
            if (at.isPresent()) return at;
        }
        return Optional.empty();
    }

    private Optional<Vec3> anywhere(ServerLevel level, Entity who) {
        RandomSource random = level.getRandom();
        BlockPos middle = ArkQuery.get().anchorage(level.getServer()).filter(a -> a.dimension() == level.dimension()).map(GlobalPos::pos).orElse(who.blockPosition());
        for (int i = 0; i < FAR_TRIES; i++) {
            int x = middle.getX() + random.nextIntBetweenInclusive(-far, far), z = middle.getZ() + random.nextIntBetweenInclusive(-far, far);
            // Loaded once, it is looked all over before another is.
            ChunkPos chunk = level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)).getPos();
            for (int j = 0; j < IN_A_CHUNK; j++) {
                if (Math.abs(x - middle.getX()) <= far && Math.abs(z - middle.getZ()) <= far) {
                    Optional<Vec3> at = stand(level, who, x, z, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
                    if (at.isPresent()) return at;
                }
                x = chunk.getBlockX(random.nextInt(16));
                z = chunk.getBlockZ(random.nextInt(16));
            }
        }
        return Optional.empty();
    }

    /** One of the floors at {@code x}, {@code z} within {@link #height} of {@code y}, with room for {@code who} on it. */
    private Optional<Vec3> stand(ServerLevel level, Entity who, int x, int z, int y) {
        List<Vec3> floors = new ArrayList<>();
        BlockPos.MutableBlockPos on = new BlockPos.MutableBlockPos();
        for (int at = Math.max(y - height - 1, level.getMinBuildHeight()); at <= Math.min(y + height, level.getMaxBuildHeight() - 1); at++) {
            on.set(x, at, z);
            VoxelShape floor = level.getBlockState(on).getCollisionShape(level, on);
            if (floor.isEmpty()) continue;
            Vec3 feet = new Vec3(x + 0.5, at + floor.max(Direction.Axis.Y), z + 0.5);
            if (level.getWorldBorder().isWithinBounds(feet) && level.noCollision(who, who.getDimensions(Pose.STANDING).makeBoundingBox(feet).deflate(1.0e-3))) floors.add(feet);
        }
        while (!floors.isEmpty()) {
            Vec3 feet = floors.remove(level.getRandom().nextInt(floors.size()));
            if (LockQuery.get().locksRound(level, BlockPos.containing(feet)).isEmpty()) return Optional.of(feet);
        }
        return Optional.empty();
    }
}
