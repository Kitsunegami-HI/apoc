package dev.apoc.facility.client.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.GunSeat;
import dev.apoc.facility.weapon.MachineGunBlockEntity;
import dev.apoc.facility.weapon.WeaponPayloads;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

/** The heavy machine gun on clients: its trigger, what its rounds look like, and how many are left. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class MachineGunClient {
    /** The particle's sprites, which the tracers are drawn with too. */
    private static SpriteSet flash;
    /** Whether the server has been told the trigger is held. */
    private static boolean held;

    private MachineGunClient() {}

    static SpriteSet flash() {
        return flash;
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FixedWeapons.SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(FixedWeapons.MACHINE_GUN.get(), MachineGunRenderer::new);
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(MachineGunRenderer.GUN);
    }

    @SubscribeEvent
    static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(FixedWeapons.MUZZLE_FLASH.get(), sprites -> {
            flash = sprites;
            return (type, level, x, y, z, dx, dy, dz) -> new MuzzleFlash(level, x, y, z, sprites);
        });
        event.registerSpriteSet(FixedWeapons.VAPOUR_TRAIL.get(), sprites -> {
            VapourTrail.sprites = sprites;
            return (type, level, x, y, z, dx, dy, dz) -> null;
        });
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocFacility.id("machine_gun_ammo"), MachineGunClient::ammo);
    }

    /** The rounds left, beside the crosshair. */
    private static void ammo(GuiGraphics graphics, DeltaTracker delta) {
        GunSeat seat = seat();
        if (seat == null || Minecraft.getInstance().options.hideGui) return;
        graphics.drawString(Minecraft.getInstance().font, Component.translatable("apoc_facility.machine_gun.ammo", seat.ammo()),
                graphics.guiWidth() / 2 + 12, graphics.guiHeight() / 2 + 8, seat.ammo() > 0 ? 0xFFFFFF : 0xFF5555);
    }

    /** The seat of the gun the player mans; null when they man none. */
    private static GunSeat seat() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() instanceof GunSeat seat ? seat : null;
    }

    /** Attacking is the trigger's, at a gun. */
    @SubscribeEvent
    static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || seat() == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        boolean now = seat() != null && Minecraft.getInstance().options.keyAttack.isDown();
        if (now == held) return;
        held = now;
        if (seat() != null) PacketDistributor.sendToServer(new WeaponPayloads.Trigger(held));
    }

    /** Both hands are on the gun. */
    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        if (seat() != null) event.setCanceled(true);
    }

    /** A round was fired. */
    public static void shot(WeaponPayloads.Shot shot) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        Vec3 muzzle = shot.muzzle(), end = shot.end(), on = end.subtract(muzzle).normalize();
        if (level.getEntity(shot.seat()) instanceof GunSeat seat) {
            if (level.getBlockEntity(seat.gun()) instanceof MachineGunBlockEntity gun) gun.kick();
            // Entity.turn takes the mouse's units, 0.15 degrees.
            if (seat == mc.player.getVehicle()) {
                double kick = FacilityConfig.machineGunRecoil() / 0.15;
                mc.player.turn(kick * (level.random.nextDouble() - 0.5), -kick);
            }
            if (seat.getFirstPassenger() != null) muzzle = muzzle.add(MachineGunRenderer.lowered(seat, seat.getFirstPassenger(), 1));
        }
        mc.particleEngine.add(new Tracer(level, muzzle, end, flash));
        level.addParticle(FixedWeapons.MUZZLE_FLASH.get(), true, muzzle.x + on.x * 0.15, muzzle.y + on.y * 0.15, muzzle.z + on.z * 0.15, 0, 0, 0);
        // Now and then: more would hide what is shot at.
        if (level.random.nextInt(4) == 0) level.addParticle(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, on.x * 0.1, on.y * 0.1, on.z * 0.1);
        if (!shot.block()) return;
        BlockPos struck = BlockPos.containing(end.add(on.scale(0.01)));
        if (level.getBlockState(struck).isAir()) return;
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(struck));
        for (int i = 0; i < 6; i++) level.addParticle(dust, true, end.x, end.y, end.z, 0, 0, 0);
        level.addParticle(ParticleTypes.SMOKE, true, end.x, end.y, end.z, 0, 0.05, 0);
    }
}
