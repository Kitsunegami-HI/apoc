package dev.apoc.medical.downed;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.medical.ApocMedical;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * The {@code PlayerActionEvent} ids a downed player may still take: every file in
 * {@code data/<namespace>/apoc_medical/downed_actions/}, added together. A file looks like
 * {@code {"actions": ["apoc_raid:fire_signal"]}} and may carry {@code neoforge:conditions}, so a pack or mod can
 * whitelist another mod's action only when that mod is installed. Anything not listed is refused. Server side.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class DownedActions {
    /** One file's worth. */
    public record Entry(List<ResourceLocation> actions) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.listOf().fieldOf("actions").forGetter(Entry::actions)
        ).apply(i, Entry::new));
    }

    private static volatile Set<ResourceLocation> allowed = Set.of();

    static final CodecJsonLoader<Entry> LOADER = new CodecJsonLoader<>("apoc_medical/downed_actions", Entry.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Entry> entries) {
            Set<ResourceLocation> all = new HashSet<>();
            entries.values().forEach(e -> all.addAll(e.actions()));
            allowed = Set.copyOf(all);
        }
    };

    private DownedActions() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Whether a downed player may take {@code action}. */
    public static boolean allowed(ResourceLocation action) {
        return allowed.contains(action);
    }
}
