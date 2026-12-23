package dev.apoc.land.look;

import com.mojang.serialization.MapCodec;
import dev.apoc.land.LandConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.common.world.ModifiableStructureInfo;
import net.neoforged.neoforge.common.world.StructureModifier;

/**
 * Structures the world is made without: there is no biome left they come in. {@code
 * data/<namespace>/neoforge/structure_modifier/}, type {@code apoc_land:nowhere}. They are there all the same for {@code
 * /place} and whoever else puts one down himself, and the game's own biome tags are as they were.
 */
public record Nowhere(HolderSet<Structure> structures) implements StructureModifier {
    public static final MapCodec<Nowhere> CODEC = RegistryCodecs.homogeneousList(Registries.STRUCTURE).fieldOf("structures").xmap(Nowhere::new, Nowhere::structures);

    @Override
    public void modify(Holder<Structure> structure, Phase phase, ModifiableStructureInfo.StructureInfo.Builder builder) {
        if (phase == Phase.REMOVE && LandConfig.LAND.get() && structures.contains(structure)) builder.getStructureSettings().setBiomes(HolderSet.empty());
    }

    @Override
    public MapCodec<? extends StructureModifier> codec() {
        return CODEC;
    }
}
