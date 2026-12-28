package dev.apoc.companion.client.wet;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.client.motion.MotionConfig;
import dev.apoc.companion.client.render.CompanionModels;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.CampfireBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class WetWorld {
    private static final Map<CompanionEntity, WetWorld> TRACKED = new WeakHashMap<>();
    public final Wetness state = new Wetness();
    public final ShoreAction.Playback playback = new ShoreAction.Playback();
    private final Vector3f[] tips = new Vector3f[ShoreAction.TIP_COUNT];
    private final int[] sampled = new int[ShoreAction.TIP_COUNT];
    private final Vector3f[] previous = new Vector3f[ShoreAction.TIP_COUNT];
    private boolean warm, earsCovered;
    private long towelStroke;
    public boolean towel(long stamp) { return towelStroke != 0 && towelStroke == stamp; }

    private WetWorld() {}

    public static @Nullable WetWorld of(CompanionEntity her) {
        return TRACKED.get(her);
    }

    /** Render samples give the next tick a world position relative to the feet. Never emit per render pass. */
    public void tip(int i, int tick, Vector3f pos, boolean directional) {
        // A bone may render several times in one tick. Never infer motion from a stale camera sample.
        if (!directional || tick != sampled[i]) previous[i] = directional && tick == sampled[i] + 1 ? tips[i] : null;
        tips[i] = pos;
        sampled[i] = tick;
    }

    /** Out of the client's level, her wetness goes: the map finds her by id, and would hand it to her as she comes back. */
    @SubscribeEvent
    static void left(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        TRACKED.keySet().removeIf(her -> her.isRemoved() || her.level() != level);
    }

    @SubscribeEvent
    static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof CompanionEntity her) || !her.level().isClientSide()) return;
        if (!MotionConfig.wetness() || her.isRemoved()) {
            TRACKED.remove(her);
            return;
        }
        var level = her.level();
        boolean rain = level.isRainingAt(BlockPos.containing(her.getEyePosition()));
        double water = her.getFluidTypeHeight(NeoForgeMod.WATER_TYPE.value());
        if (her.isUnderWater() || her.isInWater() && !her.onGround() && water >= .72) water = 2;
        WetWorld w = TRACKED.get(her);
        if (w == null) {
            if (!rain && water <= 0) return;
            w = new WetWorld();
            TRACKED.put(her, w);
        }
        if (her.tickCount % 20 == 0) w.warm = nearFire(her);
        w.state.tick(water, rain, w.warm);
        if (her.togetherPose() == dev.apoc.companion.bond.Together.Pose.BRUSH && her.reaction() != 0 && water <= 0) {
            boolean tail = dev.apoc.companion.bond.Together.opposite(her.reaction());
            if (w.state.dampFur(tail)) w.towelStroke = her.reaction();
            long age = dev.apoc.companion.bond.Together.age(her.reaction(), level.getGameTime());
            if (age >= 18 && age < 162 && w.towel(her.reaction())) w.state.groom(tail);
        } else w.towelStroke = 0;
        var model = CompanionModels.of(her);
        ShoreAction action = model == null ? null : model.shore();
        w.earsCovered = model != null && model.wet() != null && model.wet().response == WetProfile.Response.RETRIEVER
                && her.outfit().showsGear() && !her.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        boolean blocked = her.togetherPose().paired() || her.downed() || her.limp() || !her.isAlive() || her.isPassenger() || her.hurtTime > 0
                || her.talking() || !her.getMainHandItem().isEmpty() || !her.getOffhandItem().isEmpty()
                || her.stance() != Doing.Stance.STAND || her.lean() != Doing.Lean.NONE || her.onClimbable()
                || switch (her.face()) {
                    case PAIN, FLASHED, OUT, ALERT, FOCUS, ANGRY, SAD, WORRIED -> true;
                    default -> false;
                };
        double dx = her.getX() - her.xo, dz = her.getZ() - her.zo;
        boolean still = water < .18 && !her.isInWater() && dx * dx + dz * dz < .0004 && Math.abs(her.getY() - her.yo) < .02;
        w.playback.tick(action, w.state.shoreTicks(), still, blocked);
        if (!w.state.active()) TRACKED.remove(her);
        else if (water < .3 && !her.isInvisible() && her.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 24 * 24)
            w.drip(her, action);
    }

    private static boolean nearFire(CompanionEntity her) {
        var feet = her.blockPosition();
        for (var p : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            if (CampfireBlock.isLitCampfire(her.level().getBlockState(p))) return true;
        }
        return false;
    }

    private void drip(CompanionEntity her, @Nullable ShoreAction action) {
        int shore = state.shoreTicks();
        boolean shake = action == null && shore >= 6 && shore <= 24 && !her.downed() && !her.limp();
        Minecraft mc = Minecraft.getInstance();
        ParticleStatus particles = mc.options.particles().get();
        if (particles == ParticleStatus.MINIMAL) return;
        if (action != null && playback.playing(action)) {
            for (var cue : action.sprays()) {
                if (cue.tick() == playback.elapsed()) {
                    emit(her, cue.tip(), true);
                    if (particles != ParticleStatus.DECREASED) emit(her, cue.tip(), true);
                }
            }
        }
        int interval = (shake ? 2 : shore < 100 ? 4 : 15) * (particles == ParticleStatus.DECREASED ? 2 : 1);
        if ((her.tickCount + her.getId()) % interval != 0) return;
        int i = Math.floorMod((her.tickCount + her.getId()) / interval, 4);
        emit(her, i, shake && i != 2);
    }

    private void emit(CompanionEntity her, int i, boolean spray) {
        if (i < 2 && earsCovered) return;
        Vector3f tip = tips[i];
        if (tip == null || Math.abs(her.tickCount - sampled[i]) > 2 || state.beads(Wetness.band(tip.y * 32)) < .16F) return;
        var random = her.level().random;
        var droplet = Minecraft.getInstance().particleEngine.createParticle(spray ? ParticleTypes.SPLASH : ParticleTypes.FALLING_WATER,
                her.getX() + tip.x, her.getY() + tip.y, her.getZ() + tip.z,
                0, 0, 0);
        if (droplet != null) {
            droplet.scale(.38F);
            droplet.setColor(.66F, .87F, 1);
            if (spray) {
                Vector3f last = previous[i];
                double dx = last == null ? 0 : Math.clamp((tip.x - last.x) * .48, -.13, .13);
                double dz = last == null ? 0 : Math.clamp((tip.z - last.z) * .48, -.13, .13);
                droplet.setParticleSpeed(dx + (random.nextFloat() - .5) * .17, .08, dz + (random.nextFloat() - .5) * .17);
            }
        }
    }
}
