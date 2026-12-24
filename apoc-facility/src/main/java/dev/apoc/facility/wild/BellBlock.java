package dev.apoc.facility.wild;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.lib.event.NoiseEvent;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The iron bell of a fire watch. A hand or a bullet strikes it: that is heard far over the country, by whoever hunts by ear
 * too. And seldom, while somebody is about some way off and nobody near, it strikes once or twice by itself: a sound and
 * nothing else, no noise for anybody. It keeps nothing and does not tick for that; the game's random ticks see to it.
 */
public class BellBlock extends PropBlock {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    /** How far off one hears the iron, and the dull rest of it that goes on over the hills. They are played together, near and far alike. */
    private static final int CLEAR = 72, CARRIES = 192;
    public static final DeferredHolder<SoundEvent, SoundEvent> STROKE = sound("fire_bell.stroke", CLEAR), FAR = sound("fire_bell.far", CARRIES);

    /** How loud a stroke is to those who hunt by ear, in blocks, and what it is called. */
    public static final float LOUDNESS = 48;
    public static final ResourceLocation NOISE = ApocFacility.id("fire_bell");

    /** By itself it strikes only with somebody this near, but nobody nearer than that; and the second stroke comes so many ticks after the first. */
    static final int ABOUT = 112, NEAR = 28, SECOND = 26;

    public BellBlock(String id, Properties properties) {
        super(id, false, null, properties.randomTicks());
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name, int range) {
        return SOUNDS.register(name, () -> SoundEvent.createFixedRangeEvent(ApocFacility.id(name), range));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) strike(server, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        super.onProjectileHit(level, state, hit, projectile);
        if (level instanceof ServerLevel server) strike(server, hit.getBlockPos(), projectile.getOwner());
    }

    /** One stroke, by {@code who}. */
    private static void strike(ServerLevel level, BlockPos pos, @Nullable Entity who) {
        sound(level, pos);
        NoiseEvent.post(level, Vec3.atCenterOf(pos), LOUDNESS, NOISE, who);
    }

    private static void sound(ServerLevel level, BlockPos pos) {
        Vec3 at = Vec3.atCenterOf(pos);
        long take = level.random.nextLong();          // the same for both: each stroke there is has its own distance to it
        level.playSeededSound(null, at.x, at.y, at.z, STROKE, SoundSource.BLOCKS, 1, 1, take);
        level.playSeededSound(null, at.x, at.y, at.z, FAR, SoundSource.BLOCKS, 1, 1, take);
    }

    /** About once a minute, while somebody is within 128 blocks: whether it strikes by itself now. */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!FacilityConfig.fireBellStrikes() || random.nextDouble() >= FacilityConfig.fireBellChance()) return;
        List<Vec3> about = level.players().stream().filter(p -> !p.isSpectator()).map(Entity::position).toList();
        if (!fromAfar(Vec3.atCenterOf(pos), about)) return;
        sound(level, pos);
        if (random.nextInt(3) == 0) level.scheduleTick(pos, this, SECOND);
    }

    /** The second stroke. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        sound(level, pos);
    }

    /** Whether one of them hears it from some way off, and none is near enough to see that nobody strikes it. */
    static boolean fromAfar(Vec3 bell, List<Vec3> players) {
        return players.stream().noneMatch(p -> p.closerThan(bell, NEAR)) && players.stream().anyMatch(p -> p.closerThan(bell, ABOUT));
    }
}
