package dev.apoc.facility.military;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.safehouse.SafehousePower;
import dev.apoc.facility.safehouse.SafehousePowered;
import dev.apoc.facility.safehouse.SafehouseSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Four-way connecting tall industrial wire mesh perimeter fence. Within a safehouse that is on ({@link SafehousePower})
 * it is live: whoever touches it, anyone, takes a shock every half second.
 */
public class WireMeshFenceBlock extends IronBarsBlock implements SafehousePowered {
    public static final BooleanProperty LIVE = BooleanProperty.create("live");
    public static final ResourceKey<DamageType> SHOCK = ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("electric_fence"));

    public WireMeshFenceBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(LIVE, SafehousePower.at(context.getLevel(), context.getClickedPos()));
    }

    @Override
    public void power(ServerLevel level, BlockPos pos, BlockState state, boolean on) {
        if (state.getValue(LIVE) != on) level.setBlock(pos, state.setValue(LIVE, on), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel server) || !(entity instanceof LivingEntity living) || !living.isAlive()) return;
        boolean live = SafehousePower.at(level, pos);
        power(server, pos, state, live); // it may not have been loaded when that changed
        if (!live || living.invulnerableTime > 10) return;
        if (!living.hurt(level.damageSources().source(SHOCK), FacilityConfig.fenceDamage())) return;
        level.playSound(null, pos, SafehouseSounds.SHOCK.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        server.sendParticles(ParticleTypes.ELECTRIC_SPARK, (living.getX() + pos.getX() + 0.5) / 2, living.getY(0.5), (living.getZ() + pos.getZ() + 0.5) / 2,
                8, 0.15, 0.3, 0.15, 0.05);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIVE) || random.nextInt(12) != 0) return;
        level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.3, pos.getY() + random.nextDouble(),
                pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
    }
}
