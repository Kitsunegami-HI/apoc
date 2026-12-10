package dev.apoc.facility.light;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.MilitaryBlocks;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What the lamps that shine far are made of, but for the lamps ({@link MilitaryBlocks}). */
public final class FacilityLights {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocFacility.MODID);

    /** No item: the lamps alone put it. */
    public static final DeferredBlock<LightPointBlock> LIGHT_POINT = BLOCKS.registerBlock("light_point", LightPointBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.NONE).noCollission().noOcclusion().replaceable().noLootTable().instabreak().pushReaction(PushReaction.DESTROY)
            .lightLevel(state -> 15).isValidSpawn((state, level, pos, type) -> false).randomTicks());

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<LampBlockEntity>> LAMP_ENTITY = BLOCK_ENTITIES.register("lamp",
            () -> BlockEntityType.Builder.of(LampBlockEntity::new, MilitaryBlocks.SEARCHLIGHT.get(), MilitaryBlocks.MAST_HEAD.get()).build(null));

    private FacilityLights() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }
}
