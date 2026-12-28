package dev.apoc.skills;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Skills;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * apoc-skills (working name): skills learned by doing (design doc: skills). It keeps everyone's practice and shows it; what
 * was done, and what a level is good for, are the other mods', who say and ask by the lib's {@link Skills}.
 */
@Mod(ApocSkills.MODID)
public final class ApocSkills {
    public static final String MODID = "apoc_skills";

    public ApocSkills(IEventBus modBus) {
        ApocServices.provide(Skills.KEY, new Learning(), MODID);
        Practice.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(Sync.Courses.TYPE, Sync.Courses.STREAM_CODEC, (payload, context) -> Mine.courses(payload.courses()))
                .playToClient(Sync.Done.TYPE, Sync.Done.STREAM_CODEC, (payload, context) -> Mine.done(payload.done())));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
