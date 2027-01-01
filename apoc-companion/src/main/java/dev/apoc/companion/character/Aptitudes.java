package dev.apoc.companion.character;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * What a companion is born to (design doc: skills; the lead, 2026-12-26): her trade is two numbers for each skill it is about,
 * the level she comes with and the highest she can come to. By {@link Specialty}, as data ({@code
 * data/<namespace>/apoc_companion/specialties/<specialty>.json}: {@code {"apoc:sniper": [6, 12]}}), and what her character's
 * own data says of a skill ({@link Persona#skills}) in its place. Of any other she starts at nothing and comes to 10. How she
 * fights, where she stands and what she takes on first are her specialty's still, and no skill.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Aptitudes {
    public static final Codec<Skills.Grade> GRADE = Codec.intRange(0, 100).listOf(2, 2).comapFlatMap(
            l -> l.get(0) <= l.get(1) ? DataResult.success(new Skills.Grade(l.get(0), l.get(1))) : DataResult.error(() -> l + " starts above its highest"),
            g -> List.of(g.start(), g.cap()));
    public static final Codec<Map<ResourceLocation, Skills.Grade>> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, GRADE);
    public static final CodecJsonLoader<Map<ResourceLocation, Skills.Grade>> LOADER = new CodecJsonLoader<>("apoc_companion/specialties", CODEC) {};

    private Aptitudes() {}

    public static Map<ResourceLocation, Skills.Grade> of(Persona persona) {
        Map<ResourceLocation, Skills.Grade> all = new HashMap<>(LOADER.get(ApocCompanion.id(persona.specialty().getSerializedName())).orElse(Map.of()));
        all.putAll(persona.skills());
        return all;
    }

    /** Tells apoc-skills what {@code her} was born to: it does not keep that. */
    public static void endow(CompanionEntity her) {
        if (her.level().isClientSide()) return;
        Skills.get().endow(her, her.reserve() ? dev.apoc.companion.reserve.Service.grades(her) : of(her.persona()));
    }

    @SubscribeEvent
    static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof CompanionEntity her) endow(her);
    }

    /** The data read anew. */
    @SubscribeEvent
    static void reloaded(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) return;
        for (ServerLevel level : event.getPlayerList().getServer().getAllLevels()) {
            level.getAllEntities().forEach(e -> {
                if (e instanceof CompanionEntity her) endow(her);
            });
        }
    }
}
