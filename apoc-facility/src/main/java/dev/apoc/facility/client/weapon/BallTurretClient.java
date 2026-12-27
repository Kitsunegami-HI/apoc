package dev.apoc.facility.client.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.weapon.BallTurretBlockEntity;
import dev.apoc.facility.weapon.BallTurretSeat;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.WeaponPayloads;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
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
 * Client integration for the Ark Twin AA Ball Turret: BER & standalone model registration, trigger forwarding,
 * crosshair heat/overheat gauge, barrel tracers, and flak airburst particles.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class BallTurretClient {
    private static boolean held;

    private BallTurretClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FixedWeapons.BALL_TURRET_SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(FixedWeapons.BALL_TURRET.get(), BallTurretRenderer::new);
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(BallTurretRenderer.BASE_UPRIGHT);
        event.register(BallTurretRenderer.BASE_UNDERSLUNG);
        event.register(BallTurretRenderer.BALL_UPRIGHT);
        event.register(BallTurretRenderer.BALL_UNDERSLUNG);
        event.register(BallTurretRenderer.SEAT);
        event.register(BallTurretRenderer.GLASS_UPRIGHT);
        event.register(BallTurretRenderer.GLASS_UNDERSLUNG);
        event.register(BallTurretRenderer.TRUNNION);
        event.register(BallTurretRenderer.BARREL_L);
        event.register(BallTurretRenderer.BARREL_R);
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocFacility.id("aa_turret_heat"), BallTurretClient::heatHud);
    }

    private static void heatHud(GuiGraphics graphics, DeltaTracker delta) {
        BallTurretSeat seat = seat();
        Minecraft mc = Minecraft.getInstance();
        if (seat == null || mc.options.hideGui) return;

        float heat = Mth.clamp(seat.heat(), 0.0F, 100.0F);
        boolean overheated = seat.overheated();
        int cx = graphics.guiWidth() / 2;
        int cy = graphics.guiHeight() / 2 + 14;
        int width = 56;
        int x0 = cx - width / 2;
        int fill = Math.round(width * (heat / 100.0F));
        int barColor = overheated || heat >= 80.0F ? 0xFFFF4444 : (heat >= 50.0F ? 0xFFFFB020 : 0xFF4CE070);

        graphics.fill(x0 - 1, cy - 1, x0 + width + 1, cy + 5, 0xA010141C);
        if (fill > 0) {
            graphics.fill(x0, cy, x0 + fill, cy + 4, barColor);
        }

        Component label = overheated
                ? Component.translatable("apoc_facility.aa_turret.overheat")
                : Component.translatable("apoc_facility.aa_turret.heat", Math.round(heat));
        boolean flashOff = overheated && mc.level != null && (mc.level.getGameTime() / 5) % 2 == 1;
        int textColor = overheated ? (flashOff ? 0xFF992222 : 0xFFFF4444) : 0xFFE6EDF5;
        int textX = cx - mc.font.width(label) / 2;
        graphics.drawString(mc.font, label, textX, cy + 8, textColor, true);
    }

    private static @Nullable BallTurretSeat seat() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() instanceof BallTurretSeat s ? s : null;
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
        Minecraft mc = Minecraft.getInstance();
        BallTurretSeat active = seat();
        if (active != null && active.overheated() && mc.level != null && mc.level.getGameTime() % 3 == 0) {
            Vec3 c = Vec3.atCenterOf(active.turret());
            mc.level.addParticle(ParticleTypes.SMOKE,
                    c.x + (mc.level.random.nextDouble() - 0.5) * 1.4,
                    c.y + 0.4,
                    c.z + (mc.level.random.nextDouble() - 0.5) * 1.4,
                    0.0, 0.05, 0.0);
        }
        boolean now = active != null && mc.options.keyAttack.isDown();
        if (now == held) return;
        held = now;
        if (active != null) PacketDistributor.sendToServer(new WeaponPayloads.Trigger(held));
    }

    /** Handles an inbound turret round packet from the server: recoil, tracer and trail, flak burst, and impact dust. */
    public static void shot(WeaponPayloads.TurretShot shot) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        Vec3 muzzle = shot.muzzle();
        Vec3 end = shot.end();
        Vec3 on = end.subtract(muzzle).normalize();

        if (level.getEntity(shot.seat()) instanceof BallTurretSeat seat) {
            if (level.getBlockEntity(seat.turret()) instanceof BallTurretBlockEntity be) {
                be.kick(shot.left());
            }
            if (seat == mc.player.getVehicle()) {
                double kick = FacilityConfig.arkAaTurretRecoil() / 0.15;
                mc.player.turn(kick * (level.random.nextDouble() - 0.5) * 0.8, -kick);
            }
        }

        mc.particleEngine.add(new Tracer(level, muzzle, end, MachineGunClient.flash()));
        if (VapourTrail.sprites != null) mc.particleEngine.add(new VapourTrail(level, muzzle, end, shot.block() || shot.flak()));
        level.addParticle(FixedWeapons.MUZZLE_FLASH.get(), true,
                muzzle.x + on.x * 0.15, muzzle.y + on.y * 0.15, muzzle.z + on.z * 0.15, 0.0, 0.0, 0.0);
        if (level.random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, on.x * 0.12, on.y * 0.12, on.z * 0.12);
        }

        if (shot.flak()) {
            level.addParticle(ParticleTypes.POOF, true, end.x, end.y, end.z, 0.0, 0.02, 0.0);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, end.x, end.y, end.z, 0.0, 0.03, 0.0);
            for (int i = 0; i < 6; i++) {
                double vx = (level.random.nextDouble() - 0.5) * 0.45;
                double vy = (level.random.nextDouble() - 0.5) * 0.45;
                double vz = (level.random.nextDouble() - 0.5) * 0.45;
                level.addParticle(ParticleTypes.CRIT, true, end.x, end.y, end.z, vx, vy, vz);
            }
        }

        if (!shot.block()) return;
        BlockPos struck = BlockPos.containing(end.add(on.scale(0.01)));
        if (level.getBlockState(struck).isAir()) return;
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(struck));
        for (int i = 0; i < 6; i++) {
            level.addParticle(dust, true, end.x, end.y, end.z, 0.0, 0.0, 0.0);
        }
    }
}
