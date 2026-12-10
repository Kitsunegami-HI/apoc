package dev.apoc.facility.worldgen;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElementType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vanilla's {@code minecraft:single_pool_element} for a building with foundations: the layer of the template that is
 * level with the ground is {@code ground_level}; in vanilla it is always the bottom one, 0. The pieces put on to it are
 * level with it, so only the piece a building starts with needs this.
 */
public final class SunkPoolElement extends SinglePoolElement {
    private static final DeferredRegister<StructurePoolElementType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_POOL_ELEMENT, ApocFacility.MODID);

    public static final MapCodec<SunkPoolElement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            templateCodec(), processorsCodec(), projectionCodec(), overrideLiquidSettingsCodec(),
            Codec.intRange(0, 47).fieldOf("ground_level").forGetter(e -> e.groundLevel)
    ).apply(i, SunkPoolElement::new));
    private static final Supplier<StructurePoolElementType<SunkPoolElement>> TYPE = TYPES.register("sunk_pool_element", () -> () -> CODEC);

    private final int groundLevel;

    private SunkPoolElement(Either<ResourceLocation, StructureTemplate> template, Holder<StructureProcessorList> processors,
                            StructureTemplatePool.Projection projection, Optional<LiquidSettings> liquidSettings, int groundLevel) {
        super(template, processors, projection, liquidSettings);
        this.groundLevel = groundLevel;
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    @Override
    public int getGroundLevelDelta() {
        return groundLevel + 1;
    }

    @Override
    public StructurePoolElementType<?> getType() {
        return TYPE.get();
    }
}
