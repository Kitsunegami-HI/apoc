package dev.apoc.gear.ground;

import dev.apoc.gear.ApocGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers {@link GroundBackpackEntity} and {@link GroundBackpackMenu}. NeoForge converts every dropped backpack
 * {@link ItemEntity} via {@link dev.apoc.gear.CarrierItem#hasCustomEntity} and {@code createEntity} once the entity
 * joins a level (leaving {@code LivingDropsEvent} untouched so apoc-raid corpses still collect death drops).
 */
@EventBusSubscriber(modid = ApocGear.MODID)
public final class GroundBackpacks {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocGear.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<GroundBackpackEntity>> TYPE = ENTITIES.register("ground_backpack",
            () -> EntityType.Builder.<GroundBackpackEntity>of(GroundBackpackEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.6F)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .fireImmune()
                    .build("ground_backpack"));

    private GroundBackpacks() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        GroundBackpackMenu.register(modBus);
    }

    /** Builds a 3D {@link GroundBackpackEntity} inheriting position, momentum, and facing from a dropped item entity. */
    public static GroundBackpackEntity fromItemEntity(Level level, Entity source, ItemStack stack) {
        GroundBackpackEntity entity = new GroundBackpackEntity(TYPE.get(), level);
        float yaw = source.getYRot();
        if (source instanceof ItemEntity itemEntity) {
            entity.madeFrom(itemEntity);
            if (itemEntity.getOwner() != null) yaw = itemEntity.getOwner().getYRot();
        }
        entity.moveTo(source.getX(), source.getY(), source.getZ(), yaw, 0.0F);
        entity.setDeltaMovement(source.getDeltaMovement());
        entity.setBackpack(stack);
        return entity;
    }

    /**
     * NeoForge adds the ground backpack a moment after the item entity was refused, after whoever dropped it is done
     * with it: one made from {@code /give}'s fake copy stays out, else the player would have the backpack twice.
     */
    @SubscribeEvent
    static void join(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof GroundBackpackEntity pack && pack.onlyShown()) event.setCanceled(true);
    }
}
