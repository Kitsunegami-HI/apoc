package dev.apoc.instance.blueprint;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

/**
 * What a building's pieces are placed on to see what they place: empty space without chunks, light, sound or time, which
 * keeps the blocks, their block entities and the entities. So every processor and every sort of pool element does here
 * just what it does in the world, and what they left is then cut up into chunks ({@link Blueprint}). Used by one thread.
 */
public final class Canvas implements WorldGenLevel {
    private final ServerLevel level;
    private final Holder<Biome> biome;
    private final BiomeManager biomes = new BiomeManager(this, 0);
    private final RandomSource random = RandomSource.create(0);
    private final Long2ObjectOpenHashMap<BlockState[]> sections = new Long2ObjectOpenHashMap<>();
    private final Map<BlockPos, BlockEntity> blockEntities = new HashMap<>();
    private final List<Entity> entities = new ArrayList<>();
    private long subTicks;

    Canvas(ServerLevel level, Holder<Biome> biome) {
        this.level = level;
        this.biome = biome;
    }

    /** The blocks, by section, 16 by 16 by 16 of them as {@link #index} counts; null for air. */
    Long2ObjectOpenHashMap<BlockState[]> sections() {
        return sections;
    }

    Map<BlockPos, BlockEntity> blockEntities() {
        return blockEntities;
    }

    List<Entity> entities() {
        return entities;
    }

    static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    // ---- What is on it.

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState[] section = sections.get(SectionPos.asLong(pos));
        BlockState state = section == null ? null : section[index(pos.getX(), pos.getY(), pos.getZ())];
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return blockEntities.get(pos);
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursions) {
        if (isOutsideBuildHeight(pos)) return false;
        BlockState[] section = sections.computeIfAbsent(SectionPos.asLong(pos), s -> new BlockState[4096]);
        section[index(pos.getX(), pos.getY(), pos.getZ())] = state.isAir() ? null : state;
        BlockPos at = pos.immutable();
        blockEntities.remove(at);
        BlockEntity made = state.getBlock() instanceof EntityBlock block ? block.newBlockEntity(at, state) : null;
        if (made != null) blockEntities.put(at, made);
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean moving) {
        return setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drop, @Nullable Entity by, int recursions) {
        return removeBlock(pos, false);
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return entities.add(entity);
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) {
        return test.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) {
        return test.test(getFluidState(pos));
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, getMaxBuildHeight(), z);
        while (at.getY() > getMinBuildHeight() && !type.isOpaque().test(getBlockState(at.move(Direction.DOWN)))) continue;
        return at.getY() > getMinBuildHeight() || type.isOpaque().test(getBlockState(at)) ? at.getY() + 1 : at.getY();
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity but, AABB box, Predicate<? super Entity> test) {
        return entities.stream().filter(e -> e != but && e.getBoundingBox().intersects(box) && test.test(e)).toList();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB box, Predicate<? super T> test) {
        List<T> found = new ArrayList<>();
        for (Entity entity : entities) {
            T cast = entity.getBoundingBox().intersects(box) ? type.tryCast(entity) : null;
            if (cast != null && test.test(cast)) found.add(cast);
        }
        return found;
    }

    // ---- What is not there.

    @Override
    public @Nullable ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean must) {
        if (must) throw new UnsupportedOperationException("a building's piece asks for a chunk; it is placed without any");
        return null;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return false;
    }

    @Override
    public ChunkSource getChunkSource() {
        throw new UnsupportedOperationException("a building's piece asks for the chunks; it is placed without any");
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public float getShade(Direction side, boolean shade) {
        return 1;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public long nextSubTickCount() {
        return subTicks++;
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return new DifficultyInstance(level.getDifficulty(), 0, 0, 0);
    }

    @Override
    public List<? extends Player> players() {
        return Collections.emptyList();
    }

    @Override
    public void playSound(@Nullable Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {}

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}

    // ---- What is the level's it is for.

    @Override
    public ServerLevel getLevel() {
        return level;
    }

    @Override
    public MinecraftServer getServer() {
        return level.getServer();
    }

    @Override
    public long getSeed() {
        return level.getSeed();
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public LevelData getLevelData() {
        return level.getLevelData();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return level.getWorldBorder();
    }

    @Override
    public BiomeManager getBiomeManager() {
        return biomes;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public int getSeaLevel() {
        return level.getChunkSource().getGenerator().getSeaLevel();
    }

    @Override
    public DimensionType dimensionType() {
        return level.dimensionType();
    }

    @Override
    public RegistryAccess registryAccess() {
        return level.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return level.enabledFeatures();
    }
}
