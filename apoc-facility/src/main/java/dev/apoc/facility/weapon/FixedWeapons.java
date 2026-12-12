package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.MilitaryBlocks;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What the fixed weapons that fire need beside their blocks, which are with the rest in {@link MilitaryBlocks}. */
public final class FixedWeapons {
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocFacility.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocFacility.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, ApocFacility.MODID);

    /** Asked before a player mans one or pulls its trigger ({@link dev.apoc.lib.event.PlayerActionEvent}). */
    public static final ResourceLocation ACTION = ApocFacility.id("use_fixed_weapon");
    /** What its noise is ({@link dev.apoc.lib.event.NoiseEvent}). */
    public static final ResourceLocation NOISE = ApocFacility.id("machine_gun");
    public static final ResourceLocation AA_NOISE = ApocFacility.id("aa_turret");
    public static final ResourceKey<DamageType> MACHINE_GUN_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("machine_gun"));
    public static final ResourceKey<DamageType> AA_TURRET_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("aa_turret"));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<MachineGunBlockEntity>> MACHINE_GUN = BLOCK_ENTITIES.register("heavy_machine_gun",
            () -> BlockEntityType.Builder.of(MachineGunBlockEntity::new, MilitaryBlocks.HEAVY_MACHINE_GUN.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<BallTurretBlockEntity>> BALL_TURRET = BLOCK_ENTITIES.register("ark_aa_turret",
            () -> BlockEntityType.Builder.of(BallTurretBlockEntity::new,
                    MilitaryBlocks.ARK_AA_TURRET.get(), MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get()).build(null));
    public static final Supplier<EntityType<GunSeat>> SEAT = ENTITIES.register("gun_seat",
            () -> EntityType.Builder.<GunSeat>of(GunSeat::new, MobCategory.MISC).sized(0.1F, 0.1F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(10).build(ApocFacility.MODID + ":gun_seat"));
    public static final Supplier<EntityType<BallTurretSeat>> BALL_TURRET_SEAT = ENTITIES.register("ball_turret_seat",
            () -> EntityType.Builder.<BallTurretSeat>of(BallTurretSeat::new, MobCategory.MISC).sized(0.1F, 0.1F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(10).build(ApocFacility.MODID + ":ball_turret_seat"));
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE = sound("machine_gun.fire");
    /** The trigger pulled with nothing in it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> EMPTY = sound("machine_gun.empty");
    public static final DeferredHolder<SoundEvent, SoundEvent> AA_FIRE = sound("aa_turret.fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> AA_OVERHEAT = sound("aa_turret.overheat");
    public static final Supplier<SimpleParticleType> MUZZLE_FLASH = PARTICLES.register("muzzle_flash", () -> new SimpleParticleType(true));

    private FixedWeapons() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(ApocFacility.id(path)));
    }

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        PARTICLES.register(modBus);
    }
}
