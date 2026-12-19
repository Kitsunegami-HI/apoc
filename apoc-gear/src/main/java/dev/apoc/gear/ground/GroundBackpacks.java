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
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers {@link GroundBackpackEntity} and {@link GroundBackpackMenu}. NeoForge converts every dropped backpack
 * {@link ItemEntity} via {@link dev.apoc.gear.CarrierItem#hasCustomEntity} and {@code createEntity} once the entity
 * joins a level (leaving {@code LivingDropsEvent} untouched so apoc-raid corpses still collect death drops).
 */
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
        if (source instanceof ItemEntity itemEntity && itemEntity.getOwner() != null) {
            yaw = itemEntity.getOwner().getYRot();
        }
        entity.moveTo(source.getX(), source.getY(), source.getZ(), yaw, 0.0F);
        entity.setDeltaMovement(source.getDeltaMovement());
        entity.setBackpack(stack);
        return entity;
    }
}
