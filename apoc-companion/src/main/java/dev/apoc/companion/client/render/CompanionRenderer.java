package dev.apoc.companion.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Memento;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.client.squad.TouchPick;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.companion.Doing;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.anim.Faces;
import dev.apoc.companion.client.anim.Moves;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.PlayerPart;
import dev.apoc.companion.client.motion.MotionConfig;
import dev.apoc.companion.client.motion.MotionProfile;
import dev.apoc.companion.client.motion.SecondaryMotion;
import dev.apoc.companion.client.ragdoll.RagdollDebug;
import dev.apoc.companion.client.ragdoll.Ragdolls;
import dev.apoc.companion.client.wet.WetLayer;
import dev.apoc.companion.client.wet.WetPose;
import dev.apoc.companion.client.wet.WetProfile;
import dev.apoc.companion.client.wet.WetWorld;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import dev.apoc.companion.geo.util.RenderUtil;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.MountQuery;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws her: her outfit's model at half size (her models are made at two units a pixel), posed by her clips, with what
 * she wears fitted to her ({@link ArmourFits}) and what she holds at her hands' locators ({@code RightHandLocator},
 * {@code LeftHandLocator}, as on TLM's maids). Her cubes under what she wears that would poke through are left out.
 */
public final class CompanionRenderer extends EntityRenderer<CompanionEntity> {
    /** Her models are drawn at half size. */
    public static final float SCALE = 0.5F;
    /** What she holds is drawn at this share of a block per player-model unit: a player's items, a little smaller, as she is. */
    private static final float HELD = 0.85F * 0.9375F;
    /**
     * Layers of her clips, lowest first (the companion spec, sections 5 and 表情): what her face hides at rest, her body's,
     * her face, her blinks and her talk, her hair tucked under a helmet, then one-off actions over all.
     */
    public static final String REST = "rest", BASE = "base", UPPER = "upper", LEAN = "lean", FACE = "face", BLINK = "blink", TALK = "talk",
            GEAR = "gear", ACTION = "action";
    /** Her clip that tucks her hair in under what is on her head ({@link dev.apoc.companion.client.fit.Covers#HELMET_FIT}). */
    public static final String GEAR_HELMET = "gear_helmet";
    /** Fades (seconds), as the spec has them: her stance, how she holds a gun, a round fired, a reload begun; her face. */
    private static final float STANCE_FADE = 0.25F, GUN_FADE = 0.15F, FIRE_FADE = 0.05F, RELOAD_FADE = 0.1F, FACE_FADE = 0.12F;
    /** Between her blinks (seconds): at least, and at most this much more. */
    private static final float BLINK_GAP = 2.5F, BLINK_GAP_MORE = 3.5F;
    /**
     * How far up she is drawn on a seat, in blocks: vanilla has a rider's hips 0.7 over their feet, sitting or not; her
     * sitting clip has her sit on something low, her feet on the ground.
     */
    private static final float SEATED_UP = 0.3F;
    /** For the screenshot scenes: no blinking (a shot may catch her eyes shut). */
    public static volatile boolean blinks = true;

    private static final String SHORE = "shore";
    private final Map<CompanionEntity, Animator> animators = new WeakHashMap<>();
    private final Map<CompanionEntity, Seen> seen = new WeakHashMap<>();

    /**
     * What her client has seen of her so far: the counts of rounds, reloads and actions it has played (so each plays once,
     * and what happened before she came into sight does not), and what keeps a layer busy until when (seconds).
     */
    private static final class Seen {
        final SecondaryMotion motion = new SecondaryMotion();
        final BedsidePose bedside = new BedsidePose();
        int shots, reloads, actions;
        boolean downed, airborne, hurt, reloadBegun;
        float reloadStart = -1, reloadLength, upperBusy, landing, boltAt = -1, nextBlink;
        /** The mouth of her face that moves as she talks, where her talk clip cannot (it moves her everyday mouth); null for none. */
        @javax.annotation.Nullable String flap;

        Seen(CompanionEntity c) {
            shots = c.shots();
            reloads = c.reloads();
            actions = c.actions();
            downed = c.downed();
        }
    }
    private final WetLayer.Batch wetBatch = new WetLayer.Batch();
    private final ItemRenderer items;

    public CompanionRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.4F;
        this.items = context.getItemRenderer();
    }

    /** Run only in the world, after the animator and the ragdoll have had their say, before drawing any layers. */
    private void secondaryMotion(CompanionEntity her, SecondaryMotion motion, CompanionModels.Loaded loaded, Carrying.Frame frame, float partialTick,
                                 boolean helmet, WetWorld wet) {
        if (RenderSystem.getVertexSorting() == VertexSorting.ORTHOGRAPHIC_Z) return;
        double weight = MotionConfig.weight(Math.sqrt(entityRenderDispatcher.distanceToSqr(her)));
        if (weight <= 0 || loaded.motion() == MotionProfile.OFF || her.downed() || her.limp() || her.deathTime > 0 || frame.lying() || her.isPassenger()
                || her.stance() == Doing.Stance.LIE || Ragdolls.limp(her) || Ragdolls.tailOnly(her)) {
            motion.reset();
            return;
        }
        boolean chestGear = !MotionConfig.chest() || (her.outfit().showsGear() && (!her.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !Gear.of(her).get(GearSlot.RIG).isEmpty()));
        if (wet != null) WetPose.apply(loaded.rig(), loaded.wet(), wet.state, partialTick, helmet,
                loaded.shore() == null && her.getMainHandItem().isEmpty() && her.getDeltaMovement().horizontalDistanceSqr() < .02, (float) weight);
        motion.apply(loaded.motion(), (her.tickCount + (double) partialTick) / 20, frame.x(), frame.y(), frame.z(),
                frame.yaw(), weight, her.isInWater(), helmet, chestGear, wet == null ? null : wet.state);
    }

    @Override
    public ResourceLocation getTextureLocation(CompanionEntity companion) {
        return dev.apoc.companion.Outfit.texture(CompanionModels.drawn(companion));
    }

    @Override
    public void render(CompanionEntity companion, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        CompanionModels.Loaded loaded = CompanionModels.of(companion);
        if (companion.reserve() && companion.isDeadOrDying()) return; // The independent remains own the visible rig.
        // Carried by whom the camera is, in first person: not drawn at all.
        if (Carrying.hidden(companion)) return;
        // Invisible, she is not drawn, nor what she wears or holds (her name is, as vanilla's are).
        if (loaded == null || companion.isInvisibleTo(net.minecraft.client.Minecraft.getInstance().player)) {
            super.render(companion, yaw, partialTick, pose, buffers, light);
            return;
        }
        Rig rig = loaded.rig();
        float now = (companion.tickCount + partialTick) / 20F;
        ArmourFits.Worn worn = ArmourFits.worn(companion, rig);
        Seen seen = animate(companion, loaded, now, partialTick, worn.headGear());

        if (this.entityRenderDispatcher.shouldRenderHitBoxes()) RagdollDebug.draw(companion, partialTick, pose, buffers);
        pose.pushPose();
        // Carried, she hangs on her carrier's shoulder, turned as he is ({@link Carrying}); else where she is.
        Carrying.Frame frame = Carrying.frame(companion, rig, partialTick);
        WetWorld wet = loaded.wet() != null && RenderSystem.getVertexSorting() != VertexSorting.ORTHOGRAPHIC_Z
                ? WetWorld.of(companion) : null;
        secondaryMotion(companion, seen.motion, loaded, frame, partialTick, worn.headGear(), wet);
        var performance=dev.apoc.companion.compat.starbloom_orchestra.Performance.of(companion);
        if (performance!=null) PlayerAtInstrument.apply(companion,rig,performance,companion.tickCount+partialTick);
        else if (companion.togetherPose() == Pose.SOFA) SofaMotion.apply(companion, rig, partialTick);
        else if (companion.togetherPose().atHome()) RoomMotion.apply(companion,rig,partialTick);
        else TouchMotion.apply(companion, rig, partialTick, worn.headGear());
        WetLayer sheen = wet == null ? null : new WetLayer(wetBatch, wet, loaded.wet(), pose.last().pose(), companion.tickCount, now,
                Math.sqrt(entityRenderDispatcher.distanceToSqr(companion)));
        var pick = RenderSystem.getVertexSorting() == VertexSorting.ORTHOGRAPHIC_Z ? null
                : TouchPick.forModel(companion, pose.last().pose(), partialTick);
        var reach = RenderSystem.getVertexSorting() == VertexSorting.ORTHOGRAPHIC_Z ? null
                : FurReach.begin(companion, pose.last().pose(), partialTick);
        var floor = (companion.togetherPose() == Pose.LAP || companion.togetherPose() == Pose.PILLOW) && !companion.downed() && !companion.limp()
                ? new Matrix4f(pose.last().pose()).invert() : null;
        pose.translate(frame.x() - Mth.lerp(partialTick, companion.xo, companion.getX()), frame.y() - Mth.lerp(partialTick, companion.yo, companion.getY()),
                frame.z() - Mth.lerp(partialTick, companion.zo, companion.getZ()));
        float bodyYaw = performance==null ? frame.yaw() : companion.getVehicle().getYRot();
        if (frame.lying()) {
            // In a bed: her head along it to the pillow, then laid on her back (as vanilla lays one sleeping).
            pose.mulPose(Axis.YP.rotationDegrees(bodyYaw));
            pose.mulPose(Axis.XP.rotationDegrees(90));
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        }
        CompanyMotion.place(companion, rig, pose, partialTick);
        if (seated(companion) && performance==null) pose.translate(0, SEATED_UP, 0);
        if (companion.deathTime > 0 && !Ragdolls.limp(companion)) {
            float fall = Mth.sqrt((companion.deathTime + partialTick - 1) / 20F * 1.6F);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(fall, 1) * 90));
        }
        pose.scale(SCALE, SCALE, SCALE);

        Map<String, Integer> index = ArmourFits.boneIndex(rig);
        PoseStack.Pose[] poses = new PoseStack.Pose[index == null ? rig.bones().size() : index.size()];
        int overlay = LivingEntityRenderer.getOverlayCoords(companion, 0);
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(companion)));
        for (GeoBone bone : rig.model().topLevelBones()) draw(pose, bone, body, light, overlay, worn.hidden(), index, poses, false, sheen, pick, null, reach, floor);
        if (sheen != null) sheen.flush(buffers, light, overlay);

        for (ArmourFits.Piece piece : worn.pieces()) {
            for (ArmourFits.Layer layer : piece.layers()) {
                piece.mesh().render(poses, buffers.getBuffer(layer.type()), ArmourFits.light(layer, light), OverlayTexture.NO_OVERLAY, layer.colour());
            }
        }
        if (performance!=null) performance.draw(pose,buffers,light);
        else held(companion, rig, index, poses, pose, buffers, light);
        onHead(companion, rig, index, poses, pose, buffers, light);
        pose.popPose();
        if (reach != null) reach.finish(pose, buffers, light);
        super.render(companion, yaw, partialTick, pose, buffers, light);
    }

    /** Whether she sits on something that has its riders sit: a ferry's bench, a boat. Not carried, nor in a bed. */
    private static boolean seated(CompanionEntity companion) {
        return companion.getVehicle() != null && companion.getVehicle().shouldRiderSit() && Carrying.carrier(companion) == null && !Carrying.inBed(companion);
    }

    /**
     * Her clips, from what she is doing ({@link Moves}): her body's on the base layer, at the speed she goes; how she holds
     * a gun on the upper layer, a round's kick and a reload over it until they are done; a lean; one-off actions over all.
     * Her head turns to where she looks; aiming, her chest turns up or down with it. What has been seen of her, for the rest
     * of this draw: looked up again it may be gone (the map finds her by id, and lets go of one who left and came back).
     */
    private Seen animate(CompanionEntity companion, CompanionModels.Loaded loaded, float now, float partialTick, boolean headGear) {
        Animator animator = animators.computeIfAbsent(companion, c -> new Animator(REST, BASE, UPPER, LEAN, FACE, BLINK, TALK, SHORE, GEAR, ACTION));
        Seen seen = this.seen.computeIfAbsent(companion, Seen::new);
        Map<String, Clip> clips = loaded.clips();
        java.util.function.Predicate<String> has = clips::containsKey;

        // Her horizontal speed along where her body faces, and to her left (blocks a tick).
        float bodyYaw = Mth.rotLerp(partialTick, companion.yBodyRotO, companion.yBodyRot) * Mth.DEG_TO_RAD;
        boolean carried = Carrying.carrier(companion) != null, bed = Carrying.inBed(companion), riding = companion.isPassenger();
        // On a seat her legs do nothing, however fast it goes.
        double dx = riding ? 0 : companion.getX() - companion.xo, dz = riding ? 0 : companion.getZ() - companion.zo;
        double fx = -Mth.sin(bodyYaw), fz = Mth.cos(bodyYaw);
        double forward = dx * fx + dz * fz, sideways = dx * fz - dz * fx;
        // Down, or limp (out cold, waiting to be rescued): her clips have her lying ({@code downed}), under her ragdoll if she has one.
        boolean downed = companion.downed() || companion.limp();
        boolean swimming = companion.isInWater() && !companion.onGround();
        boolean climbing = !swimming && companion.onClimbable() && !companion.onGround();
        // In the air only going up or down: a client's onGround is not to be trusted for a mob standing still (no move packets).
        double dy = companion.getY() - companion.yo;
        boolean airborne = !companion.onGround() && Math.abs(dy) > 0.01 && !swimming && !climbing && !companion.isPassenger();
        boolean relaxing = companion.relaxed() && !downed && !riding && !swimming && !climbing && !airborne;
        boolean eating = !companion.meal().isEmpty() && !downed && !riding && !swimming && !climbing && !airborne;
        String kind = relaxing || eating ? null : dev.apoc.companion.GunKinds.of(companion.getMainHandItem());
        if (companion.reloads() != seen.reloads) {
            seen.reloads = companion.reloads();
            seen.reloadStart = now;
            seen.reloadLength = companion.reloadTicks() / 20F;
            seen.reloadBegun = true;
        }
        boolean reloading = seen.reloadStart >= 0 && now - seen.reloadStart < seen.reloadLength;
        Moves.State state = new Moves.State(downed, climbing, swimming, airborne, dy > 0.01,
                seated(companion) ? dev.apoc.companion.Doing.Stance.SIT : companion.stance(), forward, sideways, companion.keepsShop(), kind, companion.gun(), reloading, companion.reloadDry(), companion.lean(), carried, bed);
        Moves.Choice choice = Moves.choose(state);

        // Base: her stance and gait; a landing plays out where she stands.
        if (seen.airborne && !airborne && !downed && Moves.resolve("land", has) != null) seen.landing = now + clips.get(Moves.resolve("land", has)).length();
        seen.airborne = airborne;
        String base = now < seen.landing && "idle".equals(Moves.resolve(choice.base(), has)) ? Moves.resolve("land", has) : Moves.resolve(choice.base(), has);
        // Vehicle benches retain the authored seat height. At a picnic both heels and hips rest on the ground.
        if (companion.togetherPose() == Pose.SOFA && !downed && has.test("sit")) base = "sit";
        else if (relaxing && "sit".equals(base) && !seated(companion)) {
            GeoBone hip = loaded.rig().bone("RightLeg");
            String pose = hip != null && hip.getPivotY() > 22 ? "sit_ground_tall"
                    : companion.character().getPath().equals("kotoba") ? "sit_ground_long_tail" : "sit_ground";
            if (clips.containsKey(pose)) base = pose;
        }
        Pose pair = companion.togetherPose();
        if (carried && pair == Pose.CRADLE && !downed && !companion.limp() && has.test("carried_cradle")) base = "carried_cradle";
        if (pair.paired() && pair != Pose.HAND && pair != Pose.LINGER && has.test("idle")) base = "idle";
        if (base != null) {
            animator.play(BASE, clips.get(base), carried ? 0 : STANCE_FADE, now);
            animator.speed(BASE, choice.baseSpeed(), now);
        } else {
            animator.stop(BASE, STANCE_FADE, now);
        }

        // Upper: a reload, a round's kick and working the bolt keep it until done; else how she holds her gun, or swings her arms.
        if (seen.reloadBegun) {
            seen.reloadBegun = false;
            String r = reloading ? Moves.resolve(choice.upper(), has) : null;
            if (r != null) {
                animator.restart(UPPER, clips.get(r), RELOAD_FADE, now);
                animator.speed(UPPER, clips.get(r).length() / Math.max(0.05F, seen.reloadLength), now);
                seen.upperBusy = seen.reloadStart + seen.reloadLength;
            }
        }
        if (companion.shots() != seen.shots) {
            seen.shots = companion.shots();
            String f = Moves.resolve(Moves.fire(state), has);
            if (f != null && !reloading) {
                animator.restart(UPPER, clips.get(f), FIRE_FADE, now);
                seen.upperBusy = now + clips.get(f).length();
                seen.boltAt = dev.apoc.companion.GunKinds.manual(companion.getMainHandItem()) ? seen.upperBusy : -1;
            }
        }
        if (seen.boltAt >= 0 && now >= seen.boltAt) {
            seen.boltAt = -1;
            String bolt = Moves.resolve("apoc:bolt:" + kind, has);
            if (bolt != null && kind != null) {
                animator.restart(UPPER, clips.get(bolt), FIRE_FADE, now);
                seen.upperBusy = now + clips.get(bolt).length();
            }
        }
        if (carried || pair.paired()) {
            seen.upperBusy = 0;
            seen.boltAt = -1;
            String name = "together_" + pair.name().toLowerCase(java.util.Locale.ROOT);
            if (!Memento.handing(companion) && !carried && !downed && has.test(name)) animator.play(UPPER, clips.get(name), .16F, now);
            else animator.stop(UPPER, 0, now);
        } else if (now >= seen.upperBusy) {
            String upper = eating && clips.containsKey("act_meal") ? "act_meal" : Moves.resolve(choice.upper(), has);
            if (upper == null) {
                animator.stop(UPPER, GUN_FADE, now);
            } else if (upper.startsWith("apoc:unarmed:")) {
                // In step with her legs.
                animator.play(UPPER, clips.get(upper), GUN_FADE, now, animator.time(BASE, now));
                animator.speed(UPPER, choice.baseSpeed(), now);
            } else {
                animator.play(UPPER, clips.get(upper), GUN_FADE, now);
                animator.speed(UPPER, 1, now);
            }
        }

        String lean = Moves.resolve(choice.lean(), has);
        if (lean != null) animator.play(LEAN, clips.get(lean), GUN_FADE, now);
        else animator.stop(LEAN, GUN_FADE, now);

        // Actions: what the server says she does, at its length; a wave on greeting; getting up; a flinch when hit.
        if (companion.actions() != seen.actions) {
            seen.actions = companion.actions();
            String a = Moves.resolve(companion.action(), has);
            if (a != null) {
                animator.restart(ACTION, clips.get(a), RELOAD_FADE, now);
                animator.speed(ACTION, clips.get(a).length() / Math.max(0.05F, companion.actionTicks() / 20F), now);
            }
        }
        Clip gesture = animator.playing(ACTION);
        if (gesture != null && gesture.name().equals("act_tail_hug")
                && (!relaxing || eating || reloading || companion.gun() == Doing.Gun.AIM
                || companion.stance() != Doing.Stance.SIT || companion.getDeltaMovement().horizontalDistanceSqr() > .004))
            animator.stop(ACTION, GUN_FADE, now);
        if (gesture != null && (gesture.name().equals("act_listen") || gesture.name().equals("act_thanks"))
                && (eating || reloading || downed || carried || companion.gun() == Doing.Gun.AIM
                || (gesture.name().equals("act_listen") && !companion.relaxed()))) animator.stop(ACTION, GUN_FADE, now);
        Clip welcome = clips.get("act_welcome");
        if (welcome != null && companion.tickCount - companion.greeted < 2 && animator.playing(ACTION) != welcome) animator.restart(ACTION, welcome, GUN_FADE, now);
        if (seen.downed && !downed && clips.containsKey("act_get_up")) animator.restart(ACTION, clips.get("act_get_up"), RELOAD_FADE, now);
        seen.downed = downed;
        boolean hurt = companion.hurtTime > 0;
        if (hurt && !seen.hurt && !downed && animator.playing(ACTION) == null && clips.containsKey("act_hurt")) animator.restart(ACTION, clips.get("act_hurt"), FIRE_FADE, now);
        seen.hurt = hurt;

        // A flourish, subordinate to gameplay, a helmet and the server's action layer. The same in every pass: a shader pack's
        // shadow pass (sorted as a screen is) comes first in each frame, and stopping the layer there would begin its fade anew.
        if (carried || pair.paired()) animator.stop(ACTION, 0, now);
        WetWorld wet = WetWorld.of(companion);
        var shore = loaded.shore();
        boolean busy = pair.paired() || eating || animator.playing(ACTION) != null || now < seen.upperBusy || reloading || downed || companion.talking()
                || airborne || climbing || swimming || riding || carried || bed || hurt || Ragdolls.limp(companion) || Ragdolls.tailOnly(companion);
        if (wet != null && wet.playback.playing(shore) && busy) wet.playback.cancel();
        boolean performing = wet != null && shore != null && wet.playback.playing(shore);
        Clip expression = null;
        if (performing) {
            float at = wet.playback.time(partialTick);
            animator.play(SHORE, shore.body(), .12F, now, at);
            expression = shore.face(at);
        } else {
            animator.stop(SHORE, busy ? 0 : .14F, now);
        }
        face(companion, animator, seen, clips, now, expression);
        helmet(animator, clips, headGear, now);
        animator.apply(loaded.rig(), now);
        if (seen.flap != null) {
            // Talking with a mouth of her face's: it opens and closes to the beat of her talk clip.
            GeoBone mouth = loaded.rig().bone(seen.flap);
            float open = 0.75F + 0.45F * Math.abs(Mth.sin(now * Mth.PI * 2.4F));
            if (mouth != null && mouth.getScaleY() > 0.01F) mouth.updateScale(mouth.getScaleX(), mouth.getScaleY() * open, mouth.getScaleZ());
        }

        float pitch = Mth.lerp(partialTick, companion.xRotO, companion.getXRot());
        boolean aiming = kind != null && companion.gun() == Doing.Gun.AIM && !state.whole() && companion.stance() != Doing.Stance.PRONE;
        GeoBone chest = loaded.rig().bone("UpperBody");
        if (aiming && chest != null) chest.updateRotation(chest.getRotX() - pitch * Mth.DEG_TO_RAD, chest.getRotY(), chest.getRotZ());
        GeoBone head = loaded.rig().bone("Head");
        // Lying at rest, her head stays as her clip has it.
        if (head != null && pair == Pose.NONE && !carried && !bed && !downed && companion.stance() != Doing.Stance.LIE) {
            float headYaw = Mth.rotLerp(partialTick, companion.yHeadRotO, companion.yHeadRot) - Mth.rotLerp(partialTick, companion.yBodyRotO, companion.yBodyRot);
            float headPitch = aiming && chest != null ? 0 : pitch;
            float tracking = 1;
            if (performing) {
                float at = wet.playback.time(partialTick);
                tracking -= .9F * Mth.clamp(Math.min(at, shore.body().length() - at) / .28F, 0, 1);
            }
            head.updateRotation(head.getRotX() - tracking * headPitch * Mth.DEG_TO_RAD,
                    head.getRotY() - tracking * Mth.wrapDegrees(headYaw) * Mth.DEG_TO_RAD, head.getRotZ());
        }
        if (bed) {
            // In a bed, straight and still: her arms down at her sides (her rest pose holds them out a little).
            for (String name : new String[] {"RightArm", "LeftArm"}) {
                GeoBone arm = loaded.rig().bone(name);
                if (arm != null) arm.updateRotation(arm.getRotX(), arm.getRotY(), arm.getRotZ() * 0.2f);
            }
        } else if (downed && Moves.resolve("downed", has) == null) {
            GeoBone root = loaded.rig().bone("Root");
            // No downed clip: she lies on her back.
            if (root != null) root.updateRotation(root.getRotX() + Mth.HALF_PI, root.getRotY(), root.getRotZ());
        }
        // Her ragdoll over it all, if she is one (or her tail is), and the way out of it.
        if (RenderSystem.getVertexSorting() != VertexSorting.ORTHOGRAPHIC_Z)
            seen.bedside.apply(companion, loaded.rig(), now, bed);
        Ragdolls.pose(companion, loaded, partialTick, now);
        return seen;
    }

    /**
     * Her hair under what is on her head (the companion spec, section 2): her clip {@code gear_helmet}, if her model has one,
     * while something is drawn in her head slot, coming and going at once as the helmet does.
     */
    public static void helmet(Animator animator, Map<String, Clip> clips, boolean headGear, float now) {
        Clip tuck = clips.get(GEAR_HELMET);
        if (headGear && tuck != null) animator.play(GEAR, tuck, 0, now);
        else animator.stop(GEAR, 0, now);
    }

    /**
     * Her face (the companion spec, 表情): {@code face_rest} under everything (the parts of her face hidden by default
     * scaled to nothing), the face her server chose over her body's clips, stepping aside while an action with a face of
     * its own plays; a blink now and then, unless her eyes are shut or a clip has them; her talk clip while she says a
     * line, if her face has her everyday mouth, else that face's mouth opening and closing ({@link Seen#flap}).
     */
    private static void face(CompanionEntity companion, Animator animator, Seen seen, Map<String, Clip> clips, float now, Clip shoreFace) {
        Clip rest = clips.get(dev.apoc.companion.face.Face.REST);
        if (rest == null) return;
        animator.play(REST, rest, 0, now);
        Clip action = animator.playing(ACTION), base = animator.playing(BASE);
        boolean actionFace = Faces.keysFace(action);
        Clip face = shoreFace != null ? shoreFace : clips.get(companion.face().clip());
        if (shoreFace != null) animator.stop(BLINK, 0, now);
        if (face == null) face = clips.get(companion.face().fallback().clip());
        if (face == null) face = clips.get(dev.apoc.companion.face.Face.DEFAULT.clip());
        if (shoreFace == null && companion.face() == dev.apoc.companion.face.Face.SLEEPY && companion.stance() == Doing.Stance.LIE)
            face = clips.getOrDefault("face_sleep", face);
        // The everyday expression also keys the ears. Leave them to the gait for models with articulated lops.
        if (shoreFace == null && companion.face() == dev.apoc.companion.face.Face.DEFAULT
                && base != null && base.tracks().containsKey("RightLop")) face = null;
        if (face != null && !actionFace) animator.play(FACE, face, shoreFace == null ? FACE_FADE : 0, now);
        else animator.stop(FACE, FACE_FADE, now);
        Clip shown = animator.playing(FACE);
        float t = animator.time(FACE, now);

        if (shoreFace == null && now >= seen.nextBlink) {
            seen.nextBlink = now + BLINK_GAP + java.util.concurrent.ThreadLocalRandom.current().nextFloat() * BLINK_GAP_MORE;
            Clip blink = clips.get("act_blink");
            if (blink != null && blinks && !Faces.shut(shown, t) && !Faces.keysEyes(base) && !Faces.keysEyes(action)) {
                animator.restart(BLINK, blink, 0, now);
            }
        }

        boolean talking = companion.talking() && !actionFace && !Faces.keysMouth(base);
        String mouth = Faces.mouth(shown, t);
        Clip talk = clips.get("act_talk");
        if (talking && mouth == null && talk != null) animator.play(TALK, talk, GUN_FADE, now);
        else animator.stop(TALK, GUN_FADE, now);
        seen.flap = talking ? mouth : null;
    }

    /** {@code gone}: a bone above it is scaled to nothing, so it draws nothing (its pose is still kept, for what hangs on it). */
    private void draw(PoseStack pose, GeoBone bone, VertexConsumer buffer, int light, int overlay, Set<GeoCube> hidden,
                      Map<String, Integer> index, PoseStack.Pose[] poses, boolean gone, WetLayer wet, TouchPick pick, WheelEntry zone, FurReach reach, Matrix4f floor) {
        if (pick != null || reach != null || floor != null) {
            if (bone.getName().equals("Ear")) zone = WheelEntry.EAR;
            if (pick != null && bone.getName().equals(pick.oppositeEar())) zone = WheelEntry.EAR_OTHER;
            if (bone.getName().equals("Tail")) zone = WheelEntry.TAIL;
        }
        pose.pushPose();
        RenderUtil.prepMatrixForBone(pose, bone);
        if (floor != null && zone == WheelEntry.TAIL && !bone.isHidden()) {
            // Propagate each link's clearance to its children, preserving the simulated angles.
            float lowest = .012f;
            Matrix4f local = new Matrix4f();
            for (GeoCube cube : bone.getCubes()) {
                if (hidden.contains(cube)) continue;
                pose.pushPose();
                RenderUtil.prepMatrixForCube(pose, cube);
                local.set(floor).mul(pose.last().pose());
                for (var quad : cube.quads()) if (quad != null) for (var vertex : quad.vertices()) {
                    var v = vertex.position();
                    lowest = Math.min(lowest, local.m01()*v.x() + local.m11()*v.y() + local.m21()*v.z() + local.m31());
                }
                pose.popPose();
            }
            if (lowest < .012f) {
                local.set(floor).mul(pose.last().pose());
                if (Math.abs(local.determinant3x3()) > 1e-7f) {
                    local.invertAffine();
                    float lift = .012f - lowest;
                    pose.translate(local.m10()*lift, local.m11()*lift, local.m12()*lift);
                }
            }
        }
        if (reach != null) reach.landmark(bone, pose.last().pose());
        if (index != null) {
            Integer i = index.get(bone.getName());
            if (i != null) poses[i] = pose.last().copy();
        }
        gone |= Math.abs(bone.getScaleX()) < 1e-4F && Math.abs(bone.getScaleY()) < 1e-4F && Math.abs(bone.getScaleZ()) < 1e-4F;
        if (!bone.isHidden() && !gone) {
            if (wet != null) {
                pose.pushPose();
                wet.shape(pose, bone);
            }
            for (GeoCube cube : bone.getCubes()) {
                if (hidden.contains(cube)) continue;
                pose.pushPose();
                RenderUtil.prepMatrixForCube(pose, cube);
                if (reach != null) reach.sample(cube, pose.last().pose(), zone);
                if (pick != null) pick.cube(cube, pose.last().pose(), zone);
                cube(pose, cube, buffer, light, overlay, wet);
                pose.popPose();
            }
            if (wet != null) pose.popPose();
        }
        if (!bone.isHidingChildren()) {
            for (GeoBone child : bone.getChildBones()) draw(pose, child, buffer, light, overlay, hidden, index, poses, gone, wet, pick, zone, reach, floor);
        }
        pose.popPose();
    }

    private static void cube(PoseStack pose, GeoCube cube, VertexConsumer buffer, int light, int overlay, WetLayer wet) {
        WetProfile.Surface surface = wet == null ? null : wet.surface(cube);
        Matrix3f normalPose = pose.last().normal();
        Matrix4f posePose = pose.last().pose();
        Vector3f p = new Vector3f();
        for (GeoQuad quad : cube.quads()) {
            if (quad == null) continue;
            Vector3f n = normalPose.transform(new Vector3f(quad.normal()));
            if (RenderUtil.isFlatQuad(cube, quad) && !RenderUtil.isFacingCamera(n, posePose.transformPosition(new Vector3f(quad.vertices()[0].position())))) n.negate();
            if (surface != null) wet.collect(surface, quad, posePose, n);
            var tiles = surface == null ? null : wet.tiles(quad);
            if (tiles == null) {
                face(quad.vertices(), buffer, posePose, p, n, overlay, light, wet, surface);
            } else {
                for (var tile : tiles) face(tile.vertices(), buffer, posePose, p, n, overlay, light, wet, tile.surface());
            }
        }
    }

    private static void face(GeoVertex[] vertices, VertexConsumer buffer, Matrix4f pose, Vector3f p, Vector3f n,
                             int overlay, int light, WetLayer wet, WetProfile.Surface surface) {
        for (GeoVertex v : vertices) {
            pose.transformPosition(v.position(), p);
            int colour = surface == null ? -1 : wet.colour(surface, v.position().y());
            buffer.addVertex(p.x, p.y, p.z, colour, v.texU(), v.texV(), overlay, light, n.x, n.y, n.z);
        }
    }

    /**
     * What is on her head that her fitted armour does not draw, as a player's head layers draw it: the device mounted on
     * her helmet (lib's {@link MountQuery}: apoc-optics' goggles and headlamps, up or down as the device's model has it),
     * and something worn in her head slot that is no armour (such a device on its own), as vanilla's head layer draws it.
     * Only where what she wears is drawn ({@code Outfit#showsGear}): not in her trader's clothes.
     */
    private void onHead(CompanionEntity companion, Rig rig, Map<String, Integer> index, PoseStack.Pose[] poses, PoseStack pose,
                        MultiBufferSource buffers, int light) {
        ItemStack head = companion.getItemBySlot(EquipmentSlot.HEAD);
        if (index == null || head.isEmpty() || !companion.outfit().showsGear() || head.is(ApocCompanion.SHOP_LINING.get())) return;
        boolean armour = head.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.HEAD;
        if (!armour) onHead(companion, head, rig, index, poses, pose, buffers, light);
        ItemStack mounted = MountQuery.get().mounted(head);
        if (!mounted.isEmpty()) onHead(companion, mounted, rig, index, poses, pose, buffers, light);
    }

    /**
     * {@code stack} as worn on the head ({@link ItemDisplayContext#HEAD}), where vanilla's head layer puts it on a player's
     * head, that head fitted onto hers as her helmet is ({@link BodyFit}'s {@link PlayerPart#HAT}), but for its height: his
     * eyes onto hers (her eyes sit lower in her head than his, and goggles go in front of them). So it sits on her helmet as
     * on a player's, at her head's size, and turns and nods with her head.
     */
    private void onHead(CompanionEntity companion, ItemStack stack, Rig rig, Map<String, Integer> index, PoseStack.Pose[] poses, PoseStack pose,
                        MultiBufferSource buffers, int light) {
        BodyFit fit = ArmourFits.fit(rig);
        Integer i = index.get("Head");
        if (fit == null || i == null || poses[i] == null) return;
        BodyFit.Segment hat = fit.segments(PlayerPart.HAT).getFirst();
        PlayerPart p = PlayerPart.HAT;
        pose.pushPose();
        pose.last().pose().set(poses[i].pose());
        pose.last().normal().set(poses[i].normal());
        // A player's head (stood up, in blocks) onto hers, box onto box: her bones' poses take her model's sixteenths.
        boolean eyes = !Float.isNaN(fit.eyes());
        pose.translate(hat.cx() / 16F, (eyes ? fit.eyes() : hat.yBottom()) / 16F, hat.cz() / 16F);
        pose.scale(hat.hx() / ((p.maxX - p.minX) / 2), (hat.yTop() - hat.yBottom()) / (p.top - p.bottom), hat.hz() / ((p.maxZ - p.minZ) / 2));
        pose.translate(0, -(eyes ? PlayerPart.EYES : p.bottom) / 16F, 0);
        // A player's model as vanilla's renderer stands it up, his head where it is at rest, and what is on it.
        pose.scale(-1, -1, 1);
        pose.translate(0, -PlayerPart.STAND / 16F, 0);
        CustomHeadLayer.translateToHead(pose, false);
        items.renderStatic(companion, stack, ItemDisplayContext.HEAD, false, pose, buffers, companion.level(), light, OverlayTexture.NO_OVERLAY, companion.getId());
        pose.popPose();
    }

    /**
     * What she holds, at her hands' locators, at a player's size (her model is at half size, the items are not). Carried on
     * someone's shoulder or lying in a bed, nothing: her hands are empty (what she holds is still hers, on her).
     */
    private void held(CompanionEntity companion, Rig rig, Map<String, Integer> index, PoseStack.Pose[] poses, PoseStack pose,
                      MultiBufferSource buffers, int light) {
        var gift = Memento.handing(companion) && Together.age(companion.reaction(), companion.level().getGameTime()) < Memento.PASS
                ? Memento.of(companion) : null;
        if (index == null || companion.togetherPose() == Pose.SOFA || gift == null && companion.togetherPose().paired() || Carrying.carrier(companion) != null || Carrying.inBed(companion)) return;
        boolean dining = !companion.meal().isEmpty() && !companion.downed() && !companion.limp();
        var prop=RoomMotion.prop(companion.togetherPose());
        if (companion.relaxed() && !dining && gift == null && prop.isEmpty()) return;
        for (HumanoidArm arm : HumanoidArm.values()) {
            boolean right = arm == HumanoidArm.RIGHT;
            ItemStack stack = !prop.isEmpty() ? (right ? prop : ItemStack.EMPTY) : gift != null ? (right ? gift.display(Together.reply(companion.reaction())
                    == dev.apoc.companion.bond.Closeness.Reply.TOKEN) : ItemStack.EMPTY) : dining ? (right ? companion.meal() : ItemStack.EMPTY)
                    : right == (companion.getMainArm() == HumanoidArm.RIGHT) ? companion.getMainHandItem() : companion.getOffhandItem();
            if (stack.isEmpty()) continue;
            String name = right ? "RightHandLocator" : "LeftHandLocator";
            GeoBone locator = rig.bone(name);
            Integer i = index.get(name);
            if (locator == null || i == null || poses[i] == null) continue;
            if (gift != null || !prop.isEmpty()) {
                // Keep the drawing legible while following her moving palm, independent of wrist roll.
                var hand = new Matrix4f(pose.last().pose()).invert().mul(poses[i].pose()).transformPosition(
                        new Vector3f(locator.getPivotX(), locator.getPivotY(), locator.getPivotZ()).div(16f));
                pose.pushPose();
                pose.translate(hand.x, hand.y + .19, hand.z - .155);
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.mulPose(Axis.XP.rotationDegrees(-17));
                pose.scale(.55f, .55f, .55f);
                items.renderStatic(companion, stack, ItemDisplayContext.NONE, false, pose, buffers, companion.level(),
                        light, OverlayTexture.NO_OVERLAY, companion.getId());
                pose.popPose();
                return;
            }
            pose.pushPose();
            pose.last().pose().set(poses[i].pose());
            pose.last().normal().set(poses[i].normal());
            pose.translate(locator.getPivotX() / 16F, locator.getPivotY() / 16F, locator.getPivotZ() / 16F);
            float size = HELD / SCALE * (dining ? .54F : 1);
            pose.scale(size, size, size);
            // Her bones are y up; vanilla's arm, which third-person items are made for, is y down and turned round.
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            items.renderStatic(companion, stack, right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                    !right, pose, buffers, companion.level(), light, OverlayTexture.NO_OVERLAY, companion.getId());
            pose.popPose();
        }
    }
}
