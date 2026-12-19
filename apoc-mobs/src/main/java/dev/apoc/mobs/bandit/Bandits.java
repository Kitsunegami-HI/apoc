package dev.apoc.mobs.bandit;

import dev.apoc.lib.event.NearMissEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.npc.Concealment;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the {@link Bandit}, and the data that makes one ({@link BanditTier}, {@link BanditArms}); and the boss, a bandit
 * of a type of its own ({@code #apoc:boss}), which of them its tier says.
 */
public final class Bandits {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMobs.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMobs.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<Bandit>> BANDIT = TYPES.register("bandit", () ->
            EntityType.Builder.of(Bandit::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(8)
                    .build(ApocMobs.MODID + ":bandit"));
    private static final DeferredItem<Item> EGG = ITEMS.register("bandit_spawn_egg", () -> new DeferredSpawnEggItem(BANDIT, 0x4A4A3A, 0x8A6A4A, new Item.Properties()));
    /** A boss: which, the {@code tier} it is spawned with says. */
    public static final DeferredHolder<EntityType<?>, EntityType<Bandit>> BOSS = TYPES.register("boss", () ->
            EntityType.Builder.of(Bandit::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .build(ApocMobs.MODID + ":boss"));
    /** A boss's egg; the tab has one for each boss, which says its tier ({@link #bossEgg}). */
    private static final DeferredItem<Item> BOSS_EGG = ITEMS.register("boss_spawn_egg", () -> new DeferredSpawnEggItem(BOSS, 0x1A1A1A, 0xE8E8E8, new Item.Properties()));
    /** The bosses there are eggs of, by tier: the tab is put together on clients, which do not have the data. */
    private static final List<String> BOSSES = List.of("kirara", "nikita", "vyacheslav", "anton", "andrei", "alpha_wolf", "greg");

    /** The egg of boss {@code name}: a boss of tier {@code apoc_mobs:<name>}, called what the boss is. */
    public static ItemStack bossEgg(String name) {
        ItemStack egg = new ItemStack(BOSS_EGG.get());
        CompoundTag data = new CompoundTag();
        data.putString("id", BOSS.getId().toString());
        data.putString("tier", ApocMobs.id(name).toString());
        egg.set(DataComponents.ENTITY_DATA, CustomData.of(data));
        egg.set(DataComponents.ITEM_NAME, Component.translatable("item.apoc_mobs.boss_spawn_egg.of",
                Component.translatable("boss.apoc_mobs." + name)));
        return egg;
    }

    /** No bandit hears further than this, as a share of how far a noise carries. */
    private static final double MOST_HEARING = 3;

    private Bandits() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(BANDIT.get(), Bandit.createAttributes().build());
            event.put(BOSS.get(), Bandit.createAttributes().build());
        });
        modBus.addListener((RegisterSpawnPlacementsEvent event) -> {
            for (EntityType<Bandit> type : List.of(BANDIT.get(), BOSS.get())) {
                event.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules,
                        RegisterSpawnPlacementsEvent.Operation.REPLACE);
            }
        });
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.SPAWN_EGGS) return;
            event.accept(EGG);
            for (String boss : BOSSES) event.accept(bossEgg(boss));
        });
        modBus.addListener(Concealment::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event) -> {
            Squad.clear();
            Gunnery.clear();
        });
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> {
            event.addListener(BanditTier.LOADER);
            event.addListener(BanditArms.LOADER);
            event.addListener(Senses.LOADER);
            event.addListener(Marksmanship.LOADER);
            event.addListener(dev.apoc.mobs.npc.Tactics.LOADER);
        });
        NeoForge.EVENT_BUS.addListener(Bandits::heard);
        NeoForge.EVENT_BUS.addListener(Bandits::shotAt);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) -> {
            if (event.getEntity() instanceof net.minecraft.world.entity.animal.Wolf wolf) Hounds.watch(wolf);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) -> {
            if (Hounds.isFriendlyFire(event.getEntity(), event.getSource().getEntity())) event.setCanceled(true);
        });
    }

    /**
     * A round of a foe's goes past a bandit (lib's {@link NearMissEvent}): it is suppressed as by one it sees fly past
     * ({@link dev.apoc.mobs.npc.Awareness#suppress}), which is how it knows of those that are entities; this is for
     * those that are not, such as the AA turret's.
     */
    private static void shotAt(NearMissEvent event) {
        if (event.target() instanceof Bandit bandit && event.shooter() instanceof LivingEntity shooter && bandit.isFoe(shooter)) {
            bandit.awareness().wentPast(event.miss());
        }
    }

    /** Bandits within earshot of a noise (lib's {@link NoiseEvent}) of someone not on their side hear it, by their senses. */
    private static void heard(NoiseEvent event) {
        if (event.source() instanceof Bandit) return;
        Vec3 at = event.pos();
        double most = event.loudness() * MOST_HEARING;
        for (Bandit b : event.level().getEntitiesOfClass(Bandit.class, new AABB(at, at).inflate(most))) {
            if (!b.isAlive() || event.source() instanceof LivingEntity who && !b.isFoe(who)) continue;
            double reach = event.loudness() * b.tier().sensing().hearing();
            if (b.position().distanceToSqr(at) > reach * reach) continue;
            // With no one to fight, and no one it knows of making it, it goes to see only as likely as its tactics say.
            boolean known = event.source() instanceof LivingEntity who && b.awareness().of(who) != null;
            if (known || b.getTarget() != null || b.getRandom().nextFloat() < b.tier().fighting().investigate()) b.awareness().hear(at, event.source());
            else b.glance(at);
        }
    }
}
