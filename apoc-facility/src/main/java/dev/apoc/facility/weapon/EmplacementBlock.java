package dev.apoc.facility.weapon;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * Manned modern-military ordnance emplacement ({@code grenade_launcher}, {@code mortar}, {@code recoilless_rifle}).
 * Preserves {@link FixedWeaponBlock}'s {@code facing} and {@code broken} states and materializes a block entity when
 * legacy structures load so the movable barrel renders and fires.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public class EmplacementBlock extends FixedWeaponBlock implements EntityBlock {
    public static final MapCodec<EmplacementBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            EmplacementKind.CODEC.fieldOf("kind").forGetter(EmplacementBlock::kind),
            propertiesCodec()).apply(i, EmplacementBlock::new));

    private final EmplacementKind kind;

    public EmplacementBlock(EmplacementKind kind, Properties properties) {
        super(kind.preset(), properties);
        this.kind = kind;
    }

    public EmplacementKind kind() {
        return kind;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EmplacementBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != FixedWeapons.EMPLACEMENT.get()) return null;
        return (lvl, pos, st, be) -> EmplacementBlockEntity.serverTick((EmplacementBlockEntity) be);
    }

    @SubscribeEvent
    static void loaded(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide() || event.isNewChunk() || !(event.getChunk() instanceof LevelChunk chunk)) return;
        chunk.findBlocks(state -> state.getBlock() instanceof EmplacementBlock,
                (pos, state) -> chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(BROKEN)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer gunner) EmplacementSeat.man(gunner, pos, state);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
