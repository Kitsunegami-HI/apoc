package dev.apoc.ark.battery;

import dev.apoc.ark.ApocArk;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Machinery {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocArk.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocArk.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);

    public static final Supplier<EntityType<WatchSeat>> SEAT = ENTITIES.register("watch_seat",
            () -> EntityType.Builder.<WatchSeat>of(WatchSeat::new, MobCategory.MISC).sized(.25f, .1f)
                    .noSave().noSummon().fireImmune().updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).build("watch_seat"));
    public static final DeferredBlock<DeckMachine> MAIN_GUN = BLOCKS.register("main_gun", () -> new DeckMachine(body().lightLevel(s -> 11)));
    public static final DeferredBlock<DeckMachine> ENGINE = BLOCKS.register("drive_engine", () -> new DeckMachine(body().lightLevel(s -> 14)));
    public static final DeferredBlock<DeckMachine> THRUSTER = BLOCKS.register("vector_thruster", () -> new DeckMachine(body().lightLevel(s -> 12)));
    public static final DeferredBlock<MachinePart> PART = BLOCKS.register("machine_part", () -> new MachinePart(body()));
    public static final Supplier<BlockEntityType<MachineEntity>> MACHINE = TILES.register("deck_machine",
            () -> BlockEntityType.Builder.of(MachineEntity::new, MAIN_GUN.get(), ENGINE.get(), THRUSTER.get()).build(null));

    private Machinery() {}

    private static BlockBehaviour.Properties body() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(-1, 3600000)
                .pushReaction(PushReaction.BLOCK).noLootTable().noOcclusion().forceSolidOn()
                .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false).isValidSpawn((s, l, p, t) -> false);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TILES.register(bus);
        ENTITIES.register(bus);
    }
}
