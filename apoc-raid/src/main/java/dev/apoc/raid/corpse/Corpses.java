package dev.apoc.raid.corpse;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.GlobalPos;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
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
        CorpseEntity corpse = CorpseEntity.of(player, Regions.now(level.getServer()));
        // Fallen into the void: the corpse lies where they last stood on the ground instead (else it would be lost at once).
        if (player.getY() < level.getMinBuildHeight()) {
            GlobalPos ground = LAST_GROUND.get(player.getUUID());
            if (ground != null && ground.dimension().equals(level.dimension())) {
                corpse.moveTo(ground.pos().getX() + 0.5, ground.pos().getY(), ground.pos().getZ() + 0.5, player.getYRot(), 0);
            }
        }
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

    /** Where each player last stood on the ground, looked at once a second: for a corpse of someone who fell into the void. */
    private static final Map<UUID, GlobalPos> LAST_GROUND = new HashMap<>();

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) rememberGround(player);
    }

    /** Notes where {@code player} stands, if on the ground. */
    public static void rememberGround(ServerPlayer player) {
        if (player.onGround()) LAST_GROUND.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_GROUND.remove(event.getEntity().getUUID());
    }

    private static void spawn(ServerLevel level, CorpseEntity corpse) {
        corpse.spawned = true;
        level.addFreshEntity(corpse);
        NeoForge.EVENT_BUS.post(new CorpseEvent.Created(level, corpse.blockPosition(), corpse.getUUID(), corpse.owner().orElseThrow()));
    }
}
