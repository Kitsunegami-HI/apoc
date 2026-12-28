package dev.apoc.companion.client.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.mixV;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.render.CompanionModels;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.ragdoll.Box;
import dev.apoc.companion.ragdoll.CompanionDoll;
import dev.apoc.companion.ragdoll.Doll;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.ragdoll.TailChain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3f;

/**
 * Her ragdoll on this client (the companion spec, section 12). Out cold, or waiting to be rescued (her {@code limp}), her
 * whole body is the ragdoll's from the pose she was drawn in, pushed by her last hit if it was just now. Down but awake,
 * she plays {@code downed} and only her tail moves on its own. Coming to, or helped up, she goes from the ragdoll's pose
 * into her clips ({@code act_get_up}) over 0.4 s, her tail back to its own curve after. Worked out on client ticks; at
 * most her settings' {@code max_ragdolls} at once within their {@code range} of the camera, the rest lie as {@code downed}
 * has them. Asleep, a ragdoll is only looked at twice a second for the ground changing under it.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class Ragdolls {
    /** From the ragdoll into her clips, seconds; into being carried (not built yet). */
    static final float RISE = 0.4F, CARRY = 0.3F;
    /** Her tail goes back to its own curve this many ticks after she begins to get up, over this many (V10's preview). */
    static final int TAIL_BACK_AFTER = 21, TAIL_BACK_FOR = 27;
    /** A hit this many ticks before she goes limp pushes her as she falls. */
    static final int FRESH_HIT = 20;
    /** Asleep, how often the ground is looked at (ticks); how far she may be moved (model units) before it wakes. */
    static final int GROUND_CHECK = 10;
    static final double MOVED = 1.6;
    /** How far from where it began a ragdoll may lie before it starts over (blocks). */
    static final double FAR = 8;

    enum Mode { NONE, LIMP, TAIL, RISE }

    /** What this client has of one of her. */
    static final class State {
        Mode mode = Mode.NONE;
        int hits, hitAt = Integer.MIN_VALUE / 2;
        @Nullable RagdollSetup setup;
        /** A setup that failed her once (bad data): not tried again until the next reload. */
        @Nullable RagdollSetup broken;
        BlockPos origin = BlockPos.ZERO;
        @Nullable CompanionDoll doll;
        @Nullable TailChain tail;
        /** The body as last drawn and as of the last two ticks (solver frame); the tail's pose as of the last two ticks. */
        @Nullable List<Seg> prev, curr;
        @Nullable RigPoser.TailPose tailPrev, tailCurr;
        /** The body as her clips have it, as of the last frame drawn (solver frame): what her tail hangs on, down but awake. */
        @Nullable TailChain.Body clipBody;
        /** Coming out of the ragdoll: the body as it left it (solver frame), when, for how long; the tick it began. */
        @Nullable List<Seg> from;
        float riseAt, riseFor;
        int riseTick;
        /** Asleep: where her feet were. */
        @Nullable double[] sleptAt;
        /** In a bed: her body as last drawn there (solver frame about {@code bedOrigin}), and when; to fall from as she leaves it limp. */
        @Nullable List<Seg> bedBody;
        BlockPos bedOrigin = BlockPos.ZERO;
        int bedClock = Integer.MIN_VALUE / 2;

        boolean active() {
            return mode != Mode.NONE;
        }
    }

    private static final Map<CompanionEntity, State> STATES = new WeakHashMap<>();
    private static int clock;

    private Ragdolls() {}

    /**
     * Carried on someone's shoulder (扛人, apoc-medical's carrying): her body is her clip's ({@code carried_shoulder}), not the
     * ragdoll's, which she leaves in {@link #CARRY}; her tail hangs on its own as when down but awake. Put down, she goes limp
     * again from the pose she is drawn in.
     */
    public static boolean carried(CompanionEntity her) {
        return dev.apoc.companion.client.render.Carrying.carrier(her) != null;
    }

    /** How many are worked out on this client now. */
    public static int running() {
        int n = 0;
        for (State s : STATES.values()) if (s.active()) n++;
        return n;
    }

    /** Whether she is a ragdoll on this client now (her whole body), and whether only her tail is. */
    public static boolean limp(CompanionEntity her) {
        State s = STATES.get(her);
        return s != null && s.mode == Mode.LIMP;
    }

    /** Whether her ragdoll has come to rest (asleep), for the dev scenes. */
    public static boolean asleep(CompanionEntity her) {
        State s = STATES.get(her);
        return s != null && s.doll != null && s.doll.sleep();
    }

    public static boolean tailOnly(CompanionEntity her) {
        State s = STATES.get(her);
        return s != null && (s.mode == Mode.TAIL || s.mode == Mode.RISE);
    }

    private static State state(CompanionEntity her) {
        return STATES.computeIfAbsent(her, h -> {
            State s = new State();
            s.hits = h.hits();
            return s;
        });
    }

    private static double[] feet(CompanionEntity her, BlockPos origin, float partialTick) {
        return new double[] {32 * (Mth.lerp(partialTick, her.xo, her.getX()) - origin.getX()), 32 * (Mth.lerp(partialTick, her.yo, her.getY()) - origin.getY()),
                32 * (Mth.lerp(partialTick, her.zo, her.getZ()) - origin.getZ())};
    }

    /** Where her clips' pose stands in the solver's frame: as she is drawn ({@link dev.apoc.companion.client.render.Carrying#frame}). */
    private static RigPoser.Placement placement(CompanionEntity her, Rig rig, BlockPos origin, float partialTick) {
        dev.apoc.companion.client.render.Carrying.Frame f = dev.apoc.companion.client.render.Carrying.frame(her, rig, partialTick);
        double[] feet = {32 * (f.x() - origin.getX()), 32 * (f.y() - origin.getY()), 32 * (f.z() - origin.getZ())};
        if (!f.lying()) return RigPoser.Placement.of(f.yaw(), feet);
        // In a bed, as her renderer lays her: a quarter turn about x (on her back), then her head along the bed.
        return new RigPoser.Placement(dev.apoc.companion.ragdoll.Maths.qmul(dev.apoc.companion.ragdoll.Maths.exp(new double[] {0, Math.toRadians(f.yaw()), 0}),
                dev.apoc.companion.ragdoll.Maths.exp(new double[] {Math.PI / 2, 0, 0})), feet);
    }

    /** Whether another may be started for her: fewer than her settings allow running, and her within their range of the camera. */
    private static boolean room(CompanionEntity her, RagdollSetup setup) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return room(running(), setup.config, her.position().distanceToSqr(camera));
    }

    /** Whether one more may start, with {@code running} running, {@code distanceSq} (blocks²) from the camera. */
    static boolean room(int running, dev.apoc.companion.ragdoll.RagdollConfig config, double distanceSq) {
        return running < config.maxRagdolls() && distanceSq <= config.range() * config.range();
    }

    /**
     * After her clips have posed her ({@code rig}, shared by all of her outfit, posed for her now), the ragdoll's say:
     * started, left or kept, and written over the bones it moves.
     */
    public static void pose(CompanionEntity her, CompanionModels.Loaded loaded, float partialTick, float now) {
        State s = state(her);
        if (loaded.ragdoll() != null && loaded.ragdoll() == s.broken) return;
        try {
            pose(her, s, loaded, partialTick, now);
        } catch (RuntimeException e) {
            // A ragdoll that breaks (bad data from a resource pack, say) lies as her clips have her instead.
            org.slf4j.LoggerFactory.getLogger(Ragdolls.class).error("Her ragdoll failed; she lies as her clips have her", e);
            s.broken = loaded.ragdoll();
            stop(s);
        }
    }

    private static void pose(CompanionEntity her, State s, CompanionModels.Loaded loaded, float partialTick, float now) {
        RagdollSetup setup = loaded.ragdoll();
        if (setup == null) {
            stop(s);
            return;
        }
        if (s.setup != setup) {
            stop(s);
            s.setup = setup;
        }
        Rig rig = loaded.rig();
        // Drawn in a screen (her equipment, the hub), she is turned to face it: nothing starts or ends from that pose.
        boolean screen = com.mojang.blaze3d.systems.RenderSystem.getVertexSorting() == com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z;
        if (dev.apoc.companion.client.render.Carrying.inBed(her) && !screen) {
            // In a bed: no ragdoll and no tail of its own; she lies as drawn, and is kept in mind to fall from if she leaves it limp.
            if (s.active()) stop(s);
            s.bedOrigin = her.blockPosition();
            RigPoser.Placement at = placement(her, rig, s.bedOrigin, partialTick);
            List<Seg> body = new ArrayList<>();
            for (Seg g : RigPoser.body(rig, setup)) body.add(at.toSolver(g));
            s.bedBody = body;
            s.bedClock = clock;
            return;
        }
        // Carried, she is not limp: her clip has her on his shoulder.
        boolean limp = her.limp() && !carried(her), down = her.downed();
        if (screen) {
            limp = s.mode == Mode.LIMP;
            down = s.mode == Mode.TAIL;
        }
        // Her clips' pose, for her tail to hang on, before anything of the ragdoll goes over it.
        if (s.mode == Mode.TAIL || s.mode == Mode.RISE) s.clipBody = clipBody(her, rig, setup, s.origin, partialTick);

        if (limp && s.mode != Mode.LIMP && (s.active() || room(her, setup))) {
            start(her, s, rig, setup, partialTick);
        } else if (!limp && s.mode == Mode.LIMP) {
            // Coming to or helped up: from the ragdoll's pose into her clips (act_get_up, or downed), her tail after.
            s.mode = Mode.RISE;
            s.from = s.curr;
            s.riseAt = now;
            s.riseFor = carried(her) ? CARRY : RISE;
            s.riseTick = clock;
            s.doll = null;
            s.prev = s.curr = null;
            s.clipBody = clipBody(her, rig, setup, s.origin, partialTick);
            if (carried(her) && setup.hasTail()) {
                // Lifted onto a shoulder: her tail starts again from her clip's (it was lying on the ground) and hangs from there.
                s.tail = new TailChain(setup.skeleton.chain(), setup.config.tail(), s.clipBody, List.of());
                s.tailPrev = s.tailCurr = RigPoser.TailPose.of(s.tail, s.tail.mesh);
            }
        } else if (!limp && down && s.mode == Mode.NONE && setup.hasTail() && room(her, setup)) {
            s.mode = Mode.TAIL;
            s.origin = her.blockPosition();
            s.clipBody = clipBody(her, rig, setup, s.origin, partialTick);
            s.tail = new TailChain(setup.skeleton.chain(), setup.config.tail(), s.clipBody, List.of());
            s.tailPrev = s.tailCurr = RigPoser.TailPose.of(s.tail, s.tail.mesh);
        } else if (!limp && !down && s.mode == Mode.TAIL) {
            // Up again from down but awake: her clips get her up; her tail goes back after.
            s.mode = Mode.RISE;
            s.from = null;
            s.riseTick = clock;
        }

        switch (s.mode) {
            case LIMP -> {
                if (s.prev == null || s.curr == null) return;
                RigPoser.Placement at = placement(her, rig, s.origin, partialTick);
                List<Seg> body = new ArrayList<>();
                for (int i = 0; i < s.curr.size(); i++) body.add(at.toModel(between(s.prev.get(i), s.curr.get(i), partialTick)));
                RigPoser.write(rig, setup, body);
                if (s.tailCurr != null) RigPoser.TailPose.between(s.tailPrev, s.tailCurr, partialTick).write(rig, setup);
            }
            case TAIL, RISE -> {
                if (s.mode == Mode.RISE && s.from != null) {
                    // Each body from where the ragdoll left it to where her clips have it, in the world, so nothing sinks on the way.
                    float t = Mth.clamp((now - s.riseAt) / s.riseFor, 0, 1);
                    if (t < 1) {
                        RigPoser.Placement at = placement(her, rig, s.origin, partialTick);
                        List<Seg> clip = RigPoser.body(rig, setup), body = new ArrayList<>();
                        for (int i = 0; i < clip.size(); i++) body.add(at.toModel(between(s.from.get(i), at.toSolver(clip.get(i)), t)));
                        RigPoser.write(rig, setup, body);
                    } else {
                        s.from = null;
                    }
                }
                if (s.tailCurr != null && setup.hasTail()) RigPoser.TailPose.between(s.tailPrev, s.tailCurr, partialTick).write(rig, setup);
            }
            default -> {}
        }
    }

    private static Seg between(Seg a, Seg b, float t) {
        return b.at(mixV(a.p, b.p, t), RigPoser.slerp(a.q, b.q, t));
    }

    /** Her body as her clips have it now, in the solver's frame, with where her tail hangs. */
    private static TailChain.Body clipBody(CompanionEntity her, Rig rig, RagdollSetup setup, BlockPos origin, float partialTick) {
        RigPoser.Placement at = placement(her, rig, origin, partialTick);
        List<Seg> segs = new ArrayList<>();
        for (Seg g : RigPoser.body(rig, setup)) segs.add(at.toSolver(g));
        if (!setup.hasTail()) return TailChain.Body.of(segs);
        double[][] root = RigPoser.tailRoot(rig, setup);
        return new TailChain.Body(segs, at.pointToSolver(root[0]), at.turnToSolver(root[1]));
    }

    /** Her whole body to the ragdoll, from the pose she is drawn in now, pushed by her last hit if it was just now. */
    private static void start(CompanionEntity her, State s, Rig rig, RagdollSetup setup, float partialTick) {
        // A tail already moving is in the frame it began in: the ragdoll keeps that frame.
        BlockPos origin = s.active() && s.tail != null ? s.origin : her.blockPosition();
        RigPoser.Placement at = placement(her, rig, origin, partialTick);
        List<Seg> drawn = RigPoser.body(rig, setup);
        int n = drawn.size();
        double[][] p = new double[n][], q = new double[n][];
        // Just out of a bed: from how she lay in it, not from her clips' pose here (she falls off it, or as it goes).
        boolean fromBed = s.bedBody != null && clock - s.bedClock <= 3 && s.bedBody.size() == n;
        for (int i = 0; i < n; i++) {
            Seg g;
            if (fromBed) {
                Seg b = s.bedBody.get(i);
                g = b.at(new double[] {b.p[0] + 32 * (s.bedOrigin.getX() - origin.getX()), b.p[1] + 32 * (s.bedOrigin.getY() - origin.getY()),
                        b.p[2] + 32 * (s.bedOrigin.getZ() - origin.getZ())}, b.q);
            } else {
                g = at.toSolver(drawn.get(i));
            }
            p[i] = g.p;
            q[i] = g.q;
        }
        s.bedBody = null;
        Vector3f hit = her.lastHit();
        boolean fresh = clock - s.hitAt <= FRESH_HIT && hit.lengthSquared() > 1e-8;
        double[] dir = fresh ? new double[] {hit.x(), hit.y(), hit.z()} : new double[] {0, 0, 0};
        double power = fresh ? hit.length() : 0;
        WorldTerrain terrain = new WorldTerrain(her.level(), origin);
        double[][] box = extent(drawn.stream().map(at::toSolver).toList(), null);
        List<Box> boxes = terrain.around(box[0], box[1]);
        Doll body = new Doll(setup.skeleton, setup.config, boxes, p, q, dir, power);
        body.target = feet(her, origin, 1);
        TailChain moving = s.tail;
        CompanionDoll doll = new CompanionDoll(body, setup.hasTail() ? setup.skeleton.chain() : List.of(), boxes);
        if (moving != null && doll.tail != null) doll.tail.adopt(moving);
        s.mode = Mode.LIMP;
        s.origin = origin;
        s.doll = doll;
        s.tail = doll.tail;
        s.from = null;
        s.sleptAt = null;
        s.prev = s.curr = copy(doll.b);
        s.tailPrev = s.tailCurr = doll.tail == null ? null : RigPoser.TailPose.of(doll.tail, doll.tail.mesh);
    }

    private static void stop(State s) {
        s.mode = Mode.NONE;
        s.doll = null;
        s.tail = null;
        s.prev = s.curr = null;
        s.tailPrev = s.tailCurr = null;
        s.from = null;
        s.clipBody = null;
    }

    private static List<Seg> copy(List<Seg> segs) {
        List<Seg> out = new ArrayList<>(segs.size());
        for (Seg g : segs) out.add(g.at(g.p, g.q));
        return out;
    }

    /** The least and greatest corners of what lies there, capsules and tail bones, with room around. */
    static double[][] extent(List<Seg> body, @Nullable List<Seg> tail) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        List<Seg> all = new ArrayList<>(body);
        if (tail != null) all.addAll(tail);
        for (Seg g : all) {
            double reach = len(g.h) * 2 + g.r + 4;
            for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], g.p[k] - reach);
                hi[k] = Math.max(hi[k], g.p[k] + reach);
            }
        }
        return new double[][] {lo, hi};
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            if (mc.level == null) STATES.clear();
            return;
        }
        clock++;
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        for (Map.Entry<CompanionEntity, State> e : new ArrayList<>(STATES.entrySet())) {
            CompanionEntity her = e.getKey();
            State s = e.getValue();
            if (her.isRemoved() || her.level() != mc.level) {
                STATES.remove(her);
                continue;
            }
            if (her.hits() != s.hits) {
                s.hits = her.hits();
                s.hitAt = clock;
                Vector3f hit = her.lastHit();
                if (s.mode == Mode.LIMP && s.doll != null && hit.lengthSquared() > 1e-8) s.doll.impact(new double[] {hit.x(), hit.y(), hit.z()}, hit.length());
            }
            if (!s.active() || s.setup == null) {
                her.drawnAt(null);
                continue;
            }
            double range = s.setup.config.range();
            Vec3 at = her.position();
            if (at.distanceToSqr(camera) > range * range || at.distanceToSqr(Vec3.atLowerCornerOf(s.origin)) > FAR * FAR) {
                stop(s);
                her.drawnAt(null);
                continue;
            }
            try {
                switch (s.mode) {
                    case LIMP -> limp(her, s);
                    case TAIL, RISE -> tail(her, s);
                    default -> {}
                }
            } catch (RuntimeException ex) {
                // A ragdoll that breaks (bad data from a resource pack, say) lies as her clips have her instead.
                org.slf4j.LoggerFactory.getLogger(Ragdolls.class).error("Her ragdoll failed; she lies as her clips have her", ex);
                s.broken = s.setup;
                stop(s);
            }
            her.drawnAt(her.isPassenger() ? null : box(s));
        }
    }

    /** The box round her body as {@code s} has it, her tail left out; null while she is drawn where she stands. */
    private static @Nullable AABB box(State s) {
        List<Seg> body = s.mode == Mode.LIMP ? s.curr : s.mode == Mode.TAIL && s.clipBody != null ? s.clipBody.segs() : null;
        return body == null || body.isEmpty() ? null : box(body, s.origin);
    }

    /** The box round the capsules of {@code body} (solver frame about {@code origin}), in the world. */
    static AABB box(List<Seg> body, BlockPos origin) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (Seg g : body) {
            double[] half = rot(g.q, g.h);
            for (int k = 0; k < 3; k++) {
                double reach = Math.abs(half[k]) + g.r;
                lo[k] = Math.min(lo[k], g.p[k] - reach);
                hi[k] = Math.max(hi[k], g.p[k] + reach);
            }
        }
        return new AABB(lo[0] / 32, lo[1] / 32, lo[2] / 32, hi[0] / 32, hi[1] / 32, hi[2] / 32).move(origin);
    }

    private static void limp(CompanionEntity her, State s) {
        CompanionDoll doll = s.doll;
        if (doll == null) return;
        double[] feet = feet(her, s.origin, 1);
        doll.body.target = feet;
        WorldTerrain terrain = new WorldTerrain(her.level(), s.origin);
        if (doll.sleep()) {
            boolean moved = s.sleptAt != null && len(sub(feet, s.sleptAt)) > MOVED;
            if (moved || (clock + her.getId()) % GROUND_CHECK == 0) {
                double[][] box = extent(doll.b, doll.tail == null ? null : doll.tail.mesh);
                List<Box> boxes = terrain.around(box[0], box[1]);
                if (moved || !boxes.equals(doll.boxes)) {
                    doll.terrain(boxes);
                    s.sleptAt = null;
                }
            }
            if (doll.sleep()) {
                s.prev = s.curr;
                s.tailPrev = s.tailCurr;
                return;
            }
        } else {
            double[][] box = extent(doll.b, doll.tail == null ? null : doll.tail.mesh);
            doll.boxes(terrain.around(box[0], box[1]));
        }
        doll.tick();
        if (doll.sleep()) s.sleptAt = feet;
        s.prev = s.curr;
        s.curr = copy(doll.b);
        s.tailPrev = s.tailCurr;
        if (doll.tail != null) s.tailCurr = RigPoser.TailPose.of(doll.tail, doll.tail.mesh);
    }

    private static void tail(CompanionEntity her, State s) {
        TailChain tail = s.tail;
        TailChain.Body body = s.clipBody;
        if (s.mode == Mode.RISE && (tail == null || body == null)) {
            if (s.from == null) stop(s);
            return;
        }
        if (tail == null || body == null) return;
        double[][] box = extent(body.segs(), tail.mesh);
        List<Box> boxes = new WorldTerrain(her.level(), s.origin).around(box[0], box[1]);
        tail.integrate(body, boxes, s.setup.config.gravity(), false);
        s.tailPrev = s.tailCurr;
        List<Seg> mesh = tail.mesh;
        if (s.mode == Mode.RISE && her.downed()) {
            // Out of the ragdoll into down but awake: her tail goes on on its own.
            if (s.from == null) s.mode = Mode.TAIL;
        } else if (s.mode == Mode.RISE) {
            int k = clock - s.riseTick;
            if (k >= TAIL_BACK_AFTER) {
                double t = Mth.clamp((k - TAIL_BACK_AFTER) / (double) TAIL_BACK_FOR, 0, 1);
                t = t * t * (3 - 2 * t);
                mesh = tail.recovered(t);
                if (t >= 1 && s.from == null) {
                    // Back on her clips.
                    stop(s);
                    return;
                }
            }
        }
        s.tailCurr = RigPoser.TailPose.of(tail, mesh);
    }

    /** What to draw with F3+B: the bodies as drawn (solver frame), their joints' limits, the tail's guides; null for nothing. */
    public static @Nullable Debug debug(CompanionEntity her) {
        State s = STATES.get(her);
        if (s == null || s.setup == null || !s.active()) return null;
        return new Debug(s.setup, s.origin, s.mode == Mode.LIMP ? s.curr : null, s.tail == null ? null : s.tail.mesh, s.tail == null ? null : s.tail.guides());
    }

    public record Debug(RagdollSetup setup, BlockPos origin, @Nullable List<Seg> body, @Nullable List<Seg> tail, @Nullable double[][] guides) {
        /** A point of the solver's frame, from her feet as drawn now, in blocks. */
        public double[] fromFeet(CompanionEntity her, float partialTick, double[] p) {
            double[] feet = feet(her, origin, partialTick);
            return new double[] {(p[0] - feet[0]) / 32, (p[1] - feet[1]) / 32, (p[2] - feet[2]) / 32};
        }
    }
}
