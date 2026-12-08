package dev.apoc.raid.director;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.ApocRaid;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The director's monsters that are in a level right now, so the caps are counted without scanning the world. A monster
 * enters as it joins a level marked {@link SpawnOrigin.Kind#DIRECTOR} (spawned, or loaded again with its chunk) and
 * leaves with it (killed, removed, unloaded, off to another dimension).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class DirectorIndex {
    private static final Map<ResourceKey<Level>, Set<Mob>> MOBS = new HashMap<>();

    private DirectorIndex() {}

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On director monsters: the role of the pool entry they came from. Saved with them (only when not main). */
    public static final Supplier<AttachmentType<SpawnPool.Role>> ROLE = ATTACHMENTS.register("director_role",
            () -> AttachmentType.builder(() -> SpawnPool.Role.MAIN).serialize(SpawnPool.Role.CODEC, role -> role != SpawnPool.Role.MAIN).build());

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    static void setRole(Mob mob, SpawnPool.Role role) {
        if (role == SpawnPool.Role.MAIN) {
            if (mob.hasData(ROLE)) mob.removeData(ROLE);
        } else {
            mob.setData(ROLE, role);
        }
    }

    /**
     * Whether a mob is of {@code role}: it came from an entry of that role, or, for elites and bosses, its type is tagged
     * {@code #apoc:elite} or {@code #apoc:boss}.
     */
    public static boolean is(Mob mob, SpawnPool.Role role) {
        return mob.hasData(ROLE) && mob.getData(ROLE) == role || typeIs(mob.getType(), role);
    }

    /** Whether every mob of {@code type} is of {@code role} by its tags: {@code #apoc:elite} for elites, {@code #apoc:boss} for bosses. */
    public static boolean typeIs(EntityType<?> type, SpawnPool.Role role) {
        return switch (role) {
            case ELITE -> type.is(ApocTags.Entities.ELITE);
            case BOSS -> type.is(ApocTags.Entities.BOSS);
            default -> false;
        };
    }

    public static boolean isDirectors(Entity entity) {
        return SpawnOrigin.marked(entity) && SpawnOrigin.get(entity).kind() == SpawnOrigin.Kind.DIRECTOR;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Mob mob && isDirectors(mob)) {
            MOBS.computeIfAbsent(level.dimension(), d -> new LinkedHashSet<>()).add(mob);
        }
    }

    /** Adds one that joined before it was marked (a jockey's mount, added while its rider was finalized). */
    static void track(ServerLevel level, Mob mob) {
        if (!mob.isRemoved()) MOBS.computeIfAbsent(level.dimension(), d -> new LinkedHashSet<>()).add(mob);
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Mob mob) {
            Set<Mob> mobs = MOBS.get(level.dimension());
            if (mobs != null) mobs.remove(mob);
        }
    }

    /** The director's monsters in a level. */
    public static Collection<Mob> in(ResourceKey<Level> dimension) {
        Set<Mob> mobs = MOBS.get(dimension);
        if (mobs == null) return Set.of();
        mobs.removeIf(Entity::isRemoved); // in case one left without the event
        return Collections.unmodifiableSet(mobs);
    }

    /** The director's monsters on the server. */
    public static int total() {
        int n = 0;
        for (ResourceKey<Level> dimension : MOBS.keySet()) n += in(dimension).size();
        return n;
    }

    static void clear() {
        MOBS.clear();
    }
}
