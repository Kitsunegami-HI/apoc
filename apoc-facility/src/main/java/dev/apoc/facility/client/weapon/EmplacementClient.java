package dev.apoc.facility.client.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.weapon.EmplacementBlockEntity;
import dev.apoc.facility.weapon.EmplacementKind;
import dev.apoc.facility.weapon.EmplacementSeat;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.OrdnanceProjectile;
import dev.apoc.facility.weapon.WeaponPayloads;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.NoopRenderer;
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
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client integration for ground ordnance emplacements: model/renderer registration, trigger handling,
 * ammo & mortar elevation-range HUD, Venturi backblast particles, and HE blast plumes.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class EmplacementClient {
    private static boolean held;

    private EmplacementClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FixedWeapons.EMPLACEMENT_SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(FixedWeapons.EMPLACEMENT.get(), EmplacementRenderer::new);
        event.registerEntityRenderer(FixedWeapons.GRENADE_ROUND.get(), OrdnanceProjectileRenderer::new);
        event.registerEntityRenderer(FixedWeapons.MORTAR_SHELL.get(), OrdnanceProjectileRenderer::new);
        event.registerEntityRenderer(FixedWeapons.RECOILLESS_ROUND.get(), OrdnanceProjectileRenderer::new);
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(EmplacementRenderer.GRENADE_GUN);
        event.register(EmplacementRenderer.MORTAR_TUBE);
        event.register(EmplacementRenderer.RECOILLESS_GUN);
        event.register(OrdnanceProjectileRenderer.GRENADE);
        event.register(OrdnanceProjectileRenderer.MORTAR_SHELL);
        event.register(OrdnanceProjectileRenderer.RECOILLESS_ROUND);
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocFacility.id("emplacement_hud"), EmplacementClient::hud);
    }

    private static void hud(GuiGraphics graphics, DeltaTracker delta) {
        EmplacementSeat seat = seat();
        Minecraft mc = Minecraft.getInstance();
        if (seat == null || mc.player == null || mc.options.hideGui) return;

        int x = graphics.guiWidth() / 2 + 12;
        int y = graphics.guiHeight() / 2 + 8;
        int ammo = seat.ammo();
        graphics.drawString(mc.font, Component.translatable("apoc_facility.machine_gun.ammo", ammo),
                x, y, ammo > 0 ? 0xFFFFFF : 0xFF5555);

        if (seat.kind() == EmplacementKind.MORTAR) {
            float tubePitch = EmplacementSeat.aimPitch(EmplacementKind.MORTAR, mc.player.getXRot());
            int elevationDeg = Math.round(-tubePitch);
            int meters = OrdnanceProjectile.estimateFlatMeters(tubePitch);
            graphics.drawString(mc.font, Component.translatable("apoc_facility.mortar.sight", elevationDeg, meters),
                    x, y + 12, 0xFFE8A0);
        }
    }

    private static @Nullable EmplacementSeat seat() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() instanceof EmplacementSeat s ? s : null;
    }

    @SubscribeEvent
    static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || seat() == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        if (seat() != null) event.setCanceled(true);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        boolean now = seat() != null && Minecraft.getInstance().options.keyAttack.isDown();
        if (now == held) return;
        held = now;
        if (seat() != null) PacketDistributor.sendToServer(new WeaponPayloads.Trigger(held));
    }

    /** Handles an inbound emplacement fire packet: gun recoil kick, camera shake, flash, and rear backblast. */
    public static void shot(WeaponPayloads.EmplacementShot shot) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        EmplacementKind[] kinds = EmplacementKind.values();
        EmplacementKind kind = shot.kind() >= 0 && shot.kind() < kinds.length
                ? kinds[shot.kind()] : EmplacementKind.GRENADE_LAUNCHER;

        Vec3 muzzle = shot.muzzle();
        Vec3 aim = shot.aim().normalize();

        if (level.getEntity(shot.seat()) instanceof EmplacementSeat seat) {
            if (level.getBlockEntity(seat.gun()) instanceof EmplacementBlockEntity be) {
                be.kick();
            }
            if (seat == mc.player.getVehicle()) {
                double kick = kind.recoil() / 0.15;
                mc.player.turn(kick * (level.random.nextDouble() - 0.5) * 0.8, -kick);
            }
            if (kind == EmplacementKind.RECOILLESS_RIFLE) {
                spawnBackblast(level, Vec3.atLowerCornerOf(seat.gun()).add(kind.pivot()).subtract(aim.scale(kind.breechBack())), aim);
            }
        }

        level.addParticle(FixedWeapons.MUZZLE_FLASH.get(), true,
                muzzle.x + aim.x * 0.15, muzzle.y + aim.y * 0.15, muzzle.z + aim.z * 0.15, 0.0, 0.0, 0.0);
        for (int i = 0; i < (kind == EmplacementKind.MORTAR ? 6 : 3); i++) {
            double spread = 0.08;
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, muzzle.x, muzzle.y, muzzle.z,
                    aim.x * 0.16 + (level.random.nextDouble() - 0.5) * spread,
                    aim.y * 0.16 + (level.random.nextDouble() - 0.5) * spread,
                    aim.z * 0.16 + (level.random.nextDouble() - 0.5) * spread);
        }
    }

    private static void spawnBackblast(ClientLevel level, Vec3 nozzle, Vec3 aim) {
        Vec3 back = aim.scale(-1.0);
        for (int i = 0; i < 14; i++) {
            double speed = 0.35 + level.random.nextDouble() * 0.55;
            double sx = back.x * speed + (level.random.nextDouble() - 0.5) * 0.25;
            double sy = back.y * speed + (level.random.nextDouble() - 0.5) * 0.25;
            double sz = back.z * speed + (level.random.nextDouble() - 0.5) * 0.25;
            level.addParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    true, nozzle.x, nozzle.y, nozzle.z, sx, sy, sz);
        }
        level.addParticle(ParticleTypes.LAVA, true, nozzle.x, nozzle.y, nozzle.z,
                back.x * 0.3, back.y * 0.3, back.z * 0.3);
    }

    /** Handles an inbound explosive blast or dud kinetic impact packet. */
    public static void blast(WeaponPayloads.OrdnanceBlast blast) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 p = blast.pos();

        if (blast.dud()) {
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.CRIT, true, p.x, p.y, p.z,
                        (level.random.nextDouble() - 0.5) * 0.35, 0.15, (level.random.nextDouble() - 0.5) * 0.35);
            }
            level.addParticle(ParticleTypes.SMOKE, true, p.x, p.y, p.z, 0.0, 0.04, 0.0);
            return;
        }

        level.addParticle(ParticleTypes.EXPLOSION_EMITTER, true, p.x, p.y, p.z, 1.0, 0.0, 0.0);
        level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, p.x, p.y + 0.3, p.z, 0.0, 0.08, 0.0);
        int count = Math.max(8, Math.round(blast.radius() * 4.0F));
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count;
            double spd = 0.25 + level.random.nextDouble() * 0.35;
            level.addParticle(i % 2 == 0 ? ParticleTypes.POOF : ParticleTypes.FLAME,
                    true, p.x, p.y + 0.15, p.z,
                    Math.cos(ang) * spd, 0.08 + level.random.nextDouble() * 0.25, Math.sin(ang) * spd);
        }
    }
}
