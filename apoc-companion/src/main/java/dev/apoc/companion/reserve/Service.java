package dev.apoc.companion.reserve;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.GunSkill;
import dev.apoc.companion.character.Aptitudes;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.lib.service.Skills;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** What a reserve operator's {@link Contract} says of her. */
public final class Service {
    private Service() {}

    /** What she was born to: by the rank she was taken on as; one with no contract (an operator's command), by her trade alone. */
    public static Map<ResourceLocation, Skills.Grade> grades(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        Contract contract = server == null ? null : Hires.of(server).contract(her.getUUID());
        Rank rank = contract == null ? null : Rank.LOADER.get(contract.rank()).orElse(null);
        if (rank == null) return Aptitudes.of(her.persona());
        ResourceLocation gun = Kit.LOADER.get(contract.kit()).map(k -> GunSkill.of(k.gun(her.registryAccess(), her.persona().specialty()))).orElse(null);
        return rank.grades(her.persona(), gun);
    }

    /** {@code name}, with the rank she was taken on as. */
    public static Component ranked(Component name, @Nullable Contract contract) {
        return Optional.ofNullable(contract).<Component>map(c -> {
            MutableComponent text = Component.translatable("apoc_companion.reserve.ranked", name, Rank.name(c.rank()));
            return text;
        }).orElse(name);
    }
}
