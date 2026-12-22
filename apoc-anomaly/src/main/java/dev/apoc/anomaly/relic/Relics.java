package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.service.GearQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.concurrent.CopyOnWriteArraySet;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Has relics do what they do. Twice a second it looks where they are: on players (hands, inventory, the rig and backpack
 * they wear) and lying about. One inside another thing (the sealing case) is not looked for, and does nothing.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class Relics {
    private static final int LOOK = 10, SECOND = 20;

    /**
     * A relic, where it is.
     *
     * @param at    who has it, or itself as it lies
     * @param held  in a hand
     */
    public record Source(Entity at, ItemStack stack, Relic relic, boolean held) {
        public boolean is(Relic.Where where) {
            return switch (where) {
                case HELD -> held;
                case CARRIED -> !(at instanceof ItemEntity);
                case LYING -> at instanceof ItemEntity;
            };
        }

        /** Whether it does {@code working} where it is. */
        public boolean does(Relic.Working working) {
            return working.when().stream().anyMatch(this::is);
        }

        public Vec3 pos() {
            return at.position().add(0, at.getBbHeight() / 2, 0);
        }
    }

    private record Under(Relic.Working working, Source source) {}

    private static final Set<ItemEntity> LYING = new CopyOnWriteArraySet<>();
    private static final Map<Item, Relic> testRelics = new HashMap<>();
    private static List<Source> sources = List.of();
    private static Map<LivingEntity, Map<ResourceLocation, Under>> under = new IdentityHashMap<>();

    private Relics() {}

    /** What {@code stack} does as a relic, or null. */
    public static @Nullable Relic of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        return testRelics.isEmpty() ? stack.getItemHolder().getData(Relic.MAP) : testRelics.getOrDefault(stack.getItem(), stack.getItemHolder().getData(Relic.MAP));
    }

    /** For GameTests: {@code item} is this relic; null for what it is by its data. */
    public static void setForTests(Item item, @Nullable Relic relic) {
        if (relic == null) testRelics.remove(item);
        else testRelics.put(item, relic);
    }

    /** All there are, as last looked. */
    public static List<Source> sources() {
        return sources;
    }

    /** Gives {@code then} each working of the kind {@code effect} of each relic in {@code level} that is where it has to be for it. */
    @SuppressWarnings("unchecked")
    public static <E extends RelicEffect> void working(ServerLevel level, Class<E> effect, BiConsumer<Source, Relic.Working> then) {
        for (Source source : sources) {
            if (source.at().level() != level || source.at().isRemoved()) continue;
            for (Relic.Working working : source.relic().does()) if (effect.isInstance(working.effect()) && source.does(working)) then.accept(source, working);
        }
    }

    /** The effects of the kind {@code effect} that {@code who} is under now, as last looked: for what changes something that befalls them. */
    public static <E extends RelicEffect> List<E> on(LivingEntity who, Class<E> effect) {
        Map<ResourceLocation, Under> here = under.get(who);
        return here == null ? List.of() : here.values().stream().map(u -> u.working().effect()).filter(effect::isInstance).map(effect::cast).toList();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % LOOK != 0) return;
        look(server, server.getTickCount() % SECOND == 0);
    }

    /** Looks where they all are now, and has them do it; {@code second}: another has gone by. Public for GameTests. */
    public static void look(MinecraftServer server, boolean second) {
        List<Source> found = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.isAlive() && !p.isSpectator()) on(p, found);
        for (ItemEntity e : LYING) add(found, e, e.getItem(), false);
        sources = List.copyOf(found);
        Map<LivingEntity, Map<ResourceLocation, Under>> now = new IdentityHashMap<>();
        for (Source source : sources) {
            ServerLevel level = (ServerLevel) source.at().level();
            for (int i = 0; i < source.relic().does().size(); i++) {
                Relic.Working working = source.relic().does().get(i);
                if (!source.does(working)) continue;
                if (second) working.effect().source(level, source, working);
                ResourceLocation name = BuiltInRegistries.ITEM.getKey(source.stack().getItem()).withSuffix("/" + i);
                if (working.whom() == Relic.Whom.HOLDER) {
                    if (source.at() instanceof LivingEntity who) now.computeIfAbsent(who, w -> new HashMap<>()).putIfAbsent(name, new Under(working, source));
                    continue;
                }
                double r = working.radius();
                for (LivingEntity who : level.getEntitiesOfClass(LivingEntity.class, source.at().getBoundingBox().inflate(r), e -> e.isAlive() && !e.isSpectator()
                        && e.distanceToSqr(source.at()) <= r * r && working.whom().is(e, source.at()))) {
                    now.computeIfAbsent(who, w -> new HashMap<>()).putIfAbsent(name, new Under(working, source));
                }
            }
        }
        under.forEach((who, was) -> {
            Map<ResourceLocation, Under> still = now.getOrDefault(who, Map.of());
            if (!who.isRemoved()) was.forEach((name, u) -> {
                if (!still.containsKey(name)) u.working().effect().end(who, name);
            });
        });
        now.forEach((who, is) -> {
            Map<ResourceLocation, Under> was = under.getOrDefault(who, Map.of());
            is.forEach((name, u) -> {
                if (!was.containsKey(name)) u.working().effect().begin(who, name);
                if (second) u.working().effect().second(who, u.source());
            });
        });
        under = now;
    }

    private static void on(ServerPlayer p, List<Source> found) {
        for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
            ItemStack stack = p.getInventory().getItem(slot);
            add(found, p, stack, stack == p.getMainHandItem() || stack == p.getOffhandItem());
        }
        IItemHandler worn = GearQuery.get().carried(p);
        for (int slot = 0; slot < worn.getSlots(); slot++) add(found, p, worn.getStackInSlot(slot), false);
        // In hand on the inventory screen, it is on them still.
        add(found, p, p.containerMenu.getCarried(), false);
    }

    private static void add(List<Source> found, Entity at, ItemStack stack, boolean held) {
        Relic relic = of(stack);
        if (relic != null) found.add(new Source(at, stack, relic, held));
    }

    @SubscribeEvent
    static void came(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof ItemEntity e && of(e.getItem()) != null) LYING.add(e);
    }

    /** Says each itself as it ticks: as {@link dev.apoc.anomaly.field.About} has it, one that is not saved does not join again. */
    static void here(LyingRelic one) {
        if (!one.level().isClientSide && of(one.getItem()) != null) LYING.add(one);
    }

    @SubscribeEvent
    static void went(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof ItemEntity e) LYING.remove(e);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LYING.clear();
        sources = List.of();
        under = new IdentityHashMap<>();
    }
}
