package dev.apoc.facility.safehouse;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityMilestones;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SafehouseEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A safehouse's generator (decided item 51): anyone starts it by using it, and then the place round it is a safehouse
 * ({@link Safehouses}) until mobs break it ({@link SafehouseGeneratorBlockEntity#hit}). Nothing else does: players cannot
 * mine it, nor explosions destroy it. Used with parts ({@link #PARTS}) a broken one is whole again, and off.
 */
public class SafehouseGeneratorBlock extends PowerStateBlock implements EntityBlock {
    public static final MapCodec<SafehouseGeneratorBlock> CODEC = simpleCodec(SafehouseGeneratorBlock::new);
    /** Asked before a player starts or repairs one ({@link PlayerActionEvent}). */
    public static final ResourceLocation ACTION = ApocFacility.id("use_safehouse_generator");
    /** {@code #apoc_facility:safehouse_generator_parts}: one of these repairs a broken one. */
    public static final TagKey<Item> PARTS = TagKey.create(Registries.ITEM, ApocFacility.id("safehouse_generator_parts"));

    public SafehouseGeneratorBlock(Properties properties) {
        super(HorizontalPropBlock.ShapePreset.FULL, false, false, properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SafehouseGeneratorBlockEntity(pos, state);
    }

    /** Repairs it. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                              BlockHitResult hit) {
        if (state.getValue(STATE) != PowerState.BROKEN || !stack.is(PARTS)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION)) return ItemInteractionResult.CONSUME;
        stack.consume(1, player);
        level.setBlock(pos, state.setValue(STATE, PowerState.OFF), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7f, 1);
        FacilityMilestones.grant(player, FacilityMilestones.REPAIR);
        return ItemInteractionResult.CONSUME;
    }

    /** Starts it. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        PowerState was = state.getValue(STATE);
        if (was == PowerState.ON) return InteractionResult.PASS;
        if (was == PowerState.BROKEN || player.isSpectator()) return super.useWithoutItem(state, level, pos, player, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION)) return InteractionResult.CONSUME;
        server.setBlock(pos, state.setValue(STATE, PowerState.ON), Block.UPDATE_ALL);
        server.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1, 0.6f);
        FacilityMilestones.grant(player, FacilityMilestones.SAFEHOUSE);
        NeoForge.EVENT_BUS.post(new SafehouseEvent.Started(server, Safehouses.safehouse(pos), player instanceof ServerPlayer by ? by : null));
        return InteractionResult.CONSUME;
    }

    /** It was put here, or its state changed. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (level instanceof ServerLevel server && Safehouses.note(server, pos, state.getValue(STATE) == PowerState.ON)) SafehousePower.tell(server, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level instanceof ServerLevel server && Safehouses.note(server, pos, false)) SafehousePower.tell(server, pos);
        super.onRemove(state, level, pos, now, moved);
    }
}
