package dev.apoc.raid.loot;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** The container kinds the data packs carry ({@code data/<namespace>/apoc_raid/container_type/}); /reload reads them again. */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class ContainerTypes {
    /** What a container with no kind set is. */
    public static final ResourceLocation DEFAULT = ApocRaid.id("junk");
    /** The kinds apoc-raid ships, in the order the creative tab lists them ({@link Loot#SHIPPED} gives each its block and look). */
    public static final List<ResourceLocation> BUILT_IN = List.of(DEFAULT, ApocRaid.id("locker"), ApocRaid.id("supply"),
            ApocRaid.id("file_cabinet"), ApocRaid.id("weapon_crate"), ApocRaid.id("safe"), ApocRaid.id("wreckage"),
            ApocRaid.id("ammo_box"), ApocRaid.id("suitcase"), ApocRaid.id("sack"), ApocRaid.id("medical_cabinet"),
            ApocRaid.id("large_crate"), ApocRaid.id("egg_sac"));

    public static final CodecJsonLoader<ContainerType> LOADER = new CodecJsonLoader<>("apoc_raid/container_type", ContainerType.CODEC) {};

    private ContainerTypes() {}

    public static Optional<ContainerType> get(ResourceLocation id) {
        return LOADER.get(id);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
