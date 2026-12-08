package dev.apoc.raid.corpse;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.squad.Squads;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Corpses (design doc: apoc-raid, corpses). Made on a player's final death: the {@link LivingDeathEvent} that is still
 * standing at the lowest priority (apoc-medical cancels a death that is only a fall to the ground, so a downed player
 * leaves none, and nothing here depends on apoc-medical being installed). The corpse takes the whole inventory, slot by
 * slot, before vanilla would drop it (items with the curse of vanishing vanish, as vanilla has them), then whatever
 * else drops in the same death ({@link LivingDropsEvent}: other mods' slots). Intel keeps its sortie stamp. With
 * {@code keepInventory} on nothing drops, so there is no corpse; with nothing to hold there is none either.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Corpses {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocRaid.MODID);
    public static final Supplier<EntityType<CorpseEntity>> TYPE = ENTITIES.register("corpse",
            () -> EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
                    .sized(1.0f, 0.5f).clientTrackingRange(8).fireImmune().build("corpse"));

    /** Corpses made in this tick's deaths, waiting for the same deaths' other drops. */
    private static final Map<UUID, CorpseEntity> PENDING = new HashMap<>();

    private Corpses() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        if (!RaidConfig.corpsesEnabled() || level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        List<UUID> squad = Squads.of(level.getServer()).squadOf(player.getUUID()).map(Squads.Squad::members).orElse(List.of());
        CorpseEntity corpse = CorpseEntity.of(player, squad, Regions.now(level.getServer()));
        Inventory inventory = player.getInventory();
        for (int i = 0; i < Math.min(inventory.getContainerSize(), CorpseEntity.INVENTORY_SLOTS); i++) {
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            corpse.put(i, stack);
        }
        PENDING.put(player.getUUID(), corpse);
        if (!corpse.search().isEmpty()) spawn(level, corpse);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        CorpseEntity corpse = PENDING.get(player.getUUID());
        if (corpse == null) return;
        for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity drop = it.next();
            if (corpse.putExtra(drop.getItem().copy())) it.remove();
        }
        if (!corpse.spawned && !corpse.search().isEmpty()) spawn(player.serverLevel(), corpse);
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        PENDING.clear();
    }

    private static void spawn(ServerLevel level, CorpseEntity corpse) {
        corpse.spawned = true;
        level.addFreshEntity(corpse);
        NeoForge.EVENT_BUS.post(new CorpseEvent.Created(level, corpse.blockPosition(), corpse.getUUID(), corpse.owner().orElseThrow()));
    }
}
