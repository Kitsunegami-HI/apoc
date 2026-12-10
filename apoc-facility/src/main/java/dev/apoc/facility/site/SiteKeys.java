package dev.apoc.facility.site;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.SecurityGate;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The keys of a {@link Site}'s locked rooms: "K7R-42 Storeroom Key" opens that room there and nowhere else. A room is
 * what its lock's category says ({@code apoc_facility:military_storage}), so those of one category share a key. They turn
 * up in the site's own containers, though in none that is locked up itself, and on hostile mobs killed in it or near it.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class SiteKeys {
    /** How many blocks a container's room is followed through before it is taken to be no locked room. */
    private static final int ROOM = 8000;

    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, ApocFacility.MODID);

    static {
        MODIFIERS.register("site_keys", () -> InContainers.CODEC);
    }

    private SiteKeys() {}

    public static void register(IEventBus modBus) {
        MODIFIERS.register(modBus);
    }

    /** What players call the room behind a lock of the category {@code room}. */
    public static Component roomName(ResourceLocation room) {
        return Component.translatableWithFallback("apoc_facility.room." + room.getNamespace() + "." + room.getPath(), room.getPath());
    }

    /** The key to {@code site}'s rooms of the category {@code room}. */
    public static ItemStack key(Site site, ResourceLocation room) {
        boolean armory = room.equals(ApocFacility.id("military_armory"));
        ItemStack key = new ItemStack(armory ? FacilityItems.ARMORY_KEY.get() : FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(key, Optional.of(site.id()), List.of(room));
        key.set(DataComponents.ITEM_NAME, Component.translatable("apoc_facility.site.key", site.name(), roomName(room)));
        return key;
    }

    /** The rooms of {@code site} that want a key, by category, in the chunks that are loaded. */
    public static Set<ResourceLocation> rooms(ServerLevel level, Site site) {
        BoundingBox box = site.box();
        Set<ResourceLocation> rooms = new TreeSet<>();
        ChunkPos low = new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), high = new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()));
        for (int x = low.x; x <= high.x; x++) {
            for (int z = low.z; z <= high.z; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof SecurityLockBlockEntity lock && box.isInside(be.getBlockPos())
                            && !(be.getBlockState().getBlock() instanceof KeycardReaderBlock)) {
                        rooms.addAll(lock.lock().keyRooms());
                    }
                }
            }
        }
        return rooms;
    }

    /** The rooms of {@code site} whose keys may lie in a container at {@code pos}: all; or none, if it is in a locked room itself. */
    public static List<ResourceLocation> roomsFor(ServerLevel level, Site site, BlockPos pos) {
        Set<ResourceLocation> rooms = rooms(level, site);
        return rooms.isEmpty() || !locksRound(level, site, pos).isEmpty() ? List.of() : List.copyOf(rooms);
    }

    /** The locks that shut {@code pos} in: between it and the outside there is nothing but their doors and what cannot be broken. */
    public static Set<AccessLock> locksRound(ServerLevel level, Site site, BlockPos pos) {
        Set<AccessLock> locks = new HashSet<>();
        Set<BlockPos> room = new HashSet<>(Set.of(pos));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(room);
        while (!todo.isEmpty()) {
            BlockPos at = todo.remove();
            for (Direction to : Direction.values()) {
                BlockPos next = at.relative(to);
                if (!site.box().isInside(next) || !level.hasChunkAt(next) || room.size() > ROOM) return Set.of();
                if (level.getBlockState(next).getDestroySpeed(level, next) < 0) {
                    SecurityGate gate = SecurityGate.at(level, next);
                    if (gate != null) locks.addAll(gate.locks());
                } else if (room.add(next)) {
                    todo.add(next);
                }
            }
        }
        return locks;
    }

    /** The categories of the locks that shut {@code pos} in, for the other mods (the lib's {@code LockQuery}); none outside a site. */
    public static Set<ResourceLocation> categoriesRound(ServerLevel level, BlockPos pos) {
        return Sites.at(level, pos).map(site -> locksRound(level, site, pos).stream().flatMap(lock -> lock.allowedCategories().stream())
                .collect(Collectors.toUnmodifiableSet())).orElse(Set.of());
    }

    private static Optional<ItemStack> oneOf(Site site, List<ResourceLocation> rooms, RandomSource random) {
        return rooms.isEmpty() ? Optional.empty() : Optional.of(key(site, rooms.get(random.nextInt(rooms.size()))));
    }

    /** The key a container at {@code pos} holds, if it does, as its loot is rolled. */
    public static Optional<ItemStack> inContainer(ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextDouble() >= FacilityConfig.keyContainerChance()) return Optional.empty();
        return Sites.at(level, pos).flatMap(site -> oneOf(site, roomsFor(level, site, pos), random));
    }

    /** The key a mob killed at {@code pos} had on it, if it did. */
    public static Optional<ItemStack> onMob(ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextDouble() >= FacilityConfig.keyMobChance()) return Optional.empty();
        return Sites.near(level, pos, FacilityConfig.keyMobRange()).flatMap(site -> oneOf(site, List.copyOf(rooms(level, site)), random));
    }

    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        LivingEntity mob = event.getEntity();
        if (!(mob instanceof Enemy) || !event.isRecentlyHit() || !(mob.level() instanceof ServerLevel level)) return;
        onMob(level, mob.blockPosition(), mob.getRandom()).ifPresent(key -> {
            ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), key);
            drop.setDefaultPickUpDelay();
            event.getDrops().add(drop);
        });
    }

    /** Adds keys, and keycards ({@link KeycardDrop}), to whatever a container in a site is filled with: a search, a chest. */
    private static final class InContainers extends LootModifier {
        static final MapCodec<InContainers> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, InContainers::new));

        InContainers(LootItemCondition[] conditions) {
            super(conditions);
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
            Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
            Entity opener = context.getParamOrNull(LootContextParams.THIS_ENTITY);
            // A container's loot has a place, and no one but perhaps a player to it: no block broken, no mob killed, nothing fished.
            if (origin != null && (opener == null || opener instanceof Player) && !context.hasParam(LootContextParams.BLOCK_STATE)
                    && !context.hasParam(LootContextParams.DAMAGE_SOURCE) && !context.hasParam(LootContextParams.TOOL)) {
                BlockPos pos = BlockPos.containing(origin);
                inContainer(context.getLevel(), pos, context.getRandom()).ifPresent(loot::add);
                loot.addAll(KeycardDrop.inContainer(context.getLevel(), pos, context.getRandom()));
            }
            return loot;
        }

        @Override
        public MapCodec<? extends IGlobalLootModifier> codec() {
            return CODEC;
        }
    }
}
