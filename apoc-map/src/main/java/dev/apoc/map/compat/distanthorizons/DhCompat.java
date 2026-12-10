package dev.apoc.map.compat.distanthorizons;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthDirection;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderProxy;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiAfterRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import java.util.function.BooleanSupplier;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * Distant Horizons, through its public API only (compiled against its API jar; nothing of it is bundled, no mixin, its
 * config untouched). Loaded only when DH is there: callers check {@code ModList} first.
 *
 * <p>DH draws its terrain into its own colour and depth textures with its own projection, then copies only the colour
 * into the picture, so the world's depth still reads "sky" where DH drew. The far view therefore reads DH's depth texture
 * and compares distances per pixel: whichever is nearer shows. Two of DH's events are used: before it draws (its
 * projection and planes for this frame) and after it has copied its colour in (the moment the far view composites when no
 * shader pack is on: DH's terrain is in the picture, vanilla's terrain not yet).
 *
 * <p>It is built against DH's API {@value #API_MAJOR}.{@value #API_MINOR} and switches itself off for any other major
 * version or an older minor one. Anything of DH's it touches that turns out missing or changed (a {@link LinkageError})
 * also switches it off, logged once: the far view then simply ignores DH, and DH's event dispatch or the frame never sees
 * the error.
 */
public final class DhCompat {
    private static final Logger LOG = LogUtils.getLogger();
    /** The DH API this was built and tested against (DH 3.4.1). */
    public static final int API_MAJOR = 7, API_MINOR = 3;
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static volatile boolean projectionKnown;
    private static volatile float nearPlane, farPlane;
    /** Off until {@link #init} succeeds, and for good after any linkage failure. */
    private static volatile boolean disabled = true;

    private DhCompat() {}

    /**
     * Listens to DH's render events, if its API is one this was built for. {@code wanted} says whether a far view is
     * shown (else the before-render listener returns at once); {@code afterRender} runs on the render thread each time DH
     * has drawn a frame, shown or not, so the far view knows DH is drawing from its first frame on. Returns whether DH is
     * in use.
     */
    public static boolean init(BooleanSupplier wanted, Runnable afterRender) {
        try {
            int major = DhApi.getApiMajorVersion(), minor = DhApi.getApiMinorVersion();
            if (major != API_MAJOR || minor < API_MINOR) {
                LOG.warn("apoc-map: Distant Horizons {} has API {}.{}; built against {}.{}, so the far view ignores Distant Horizons",
                        DhApi.getModVersion(), major, minor, API_MAJOR, API_MINOR);
                return false;
            }
            DhApi.events.bind(DhApiBeforeRenderEvent.class, new DhApiBeforeRenderEvent() {
                @Override
                public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                    if (disabled || !wanted.getAsBoolean()) return;
                    try {
                        // A shader pack's shadow pass also comes through here, with an orthographic projection: keep only
                        // the perspective one the picture is drawn with (the shadow pass runs first, so the last one wins).
                        DhApiRenderParam p = event.value;
                        if (toJoml(p.dhProjectionMatrix, PROJECTION)) {
                            nearPlane = p.nearClipPlane;
                            farPlane = p.farClipPlane;
                            projectionKnown = true;
                        }
                    } catch (LinkageError e) {
                        fail("reading its render event", e);
                    }
                }
            });
            DhApi.events.bind(DhApiAfterRenderEvent.class, new DhApiAfterRenderEvent() {
                @Override
                public void afterRender(DhApiEventParam<Void> event) {
                    if (disabled) return;
                    afterRender.run();
                }
            });
            disabled = false;
            LOG.info("apoc-map: Distant Horizons {} (API {}.{}) found; the far view gives way to its terrain where it is nearer",
                    DhApi.getModVersion(), major, minor);
            return true;
        } catch (LinkageError e) {
            // Still off at this point, so fail() would only log at debug: say it here.
            LOG.warn("apoc-map: Distant Horizons' API failed while starting; the far view ignores Distant Horizons", e);
            disabled = true;
            return false;
        }
    }

    /** Whether DH is in use: its API matched and nothing of it has failed to link since. */
    public static boolean usable() {
        return !disabled;
    }

    private static void fail(String doing, LinkageError e) {
        if (!disabled) LOG.warn("apoc-map: Distant Horizons' API failed while {}; the far view ignores Distant Horizons from now on", doing, e);
        else LOG.debug("apoc-map: Distant Horizons' API failed while {}", doing, e);
        disabled = true;
    }

    /** DH's depth texture (GL name), or 0 when DH cannot say. */
    public static int depthTexture() {
        if (disabled) return 0;
        try {
            IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
            if (proxy == null) return 0;
            DhApiResult<Integer> r = proxy.getDhDepthTextureGlId();
            return r != null && r.success && r.payload != null ? r.payload : 0;
        } catch (LinkageError e) {
            fail("asking for its depth texture", e);
            return 0;
        }
    }

    /** DH's projection for this frame into {@code dest}; false until DH has drawn once. */
    public static boolean projection(Matrix4f dest) {
        if (disabled || !projectionKnown) return false;
        dest.set(PROJECTION);
        return true;
    }

    /**
     * The projection DH's depth was written with when a shader pack draws DH's terrain: not DH's own. Iris draws it with
     * the pack's programs and a projection it builds itself (Iris 1.8, in its handler for DH's render-pass event): the
     * world's field of view and aspect, and DH's near and far planes for the frame (the render event's
     * {@code nearClipPlane}, {@code farClipPlane}), in ordinary OpenGL depth. Rebuilt the same way here; if Iris changes
     * how it builds it, this has to follow.
     */
    public static boolean shaderPackProjection(Matrix4f world, Matrix4f dest) {
        float near = nearPlane, far = farPlane;
        if (disabled || !projectionKnown || !(near > 0) || !(far > near)) return false;
        dest.setPerspective(2 * (float) Math.atan(1 / world.m11()), world.m11() / world.m00(), near, far);
        return true;
    }

    /** Whether DH's depth runs 1 near to 0 far. */
    public static boolean reverseZ() {
        if (disabled) return false;
        try {
            IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
            return proxy != null && proxy.getDepthDirection() == EDhApiDepthDirection.REVERSE_Z;
        } catch (LinkageError e) {
            fail("asking for its depth direction", e);
            return false;
        }
    }

    /** Whether DH's clip-space depth runs 0 to 1 rather than -1 to 1. */
    public static boolean zeroToOne() {
        if (disabled) return false;
        try {
            IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
            return proxy != null && proxy.getDepthRange() == EDhApiDepthRange.ZERO_TO_POS_ONE;
        } catch (LinkageError e) {
            fail("asking for its depth range", e);
            return false;
        }
    }

    /**
     * A perspective matrix of DH's into JOML's; false (and {@code dest} untouched) for anything else. DH's fields name
     * row then column; which way round is read from the perspective's -1 rather than assumed.
     */
    static boolean toJoml(DhApiMat4f m, Matrix4f dest) {
        if (m == null) return false;
        if (Math.abs(m.m32 + 1) < 1e-3f && Math.abs(m.m33) < 1e-3f) {
            // Row-major names: m32 is row 3, column 2.
            dest.set(m.m00, m.m10, m.m20, m.m30, m.m01, m.m11, m.m21, m.m31, m.m02, m.m12, m.m22, m.m32, m.m03, m.m13, m.m23, m.m33);
            return true;
        }
        if (Math.abs(m.m23 + 1) < 1e-3f && Math.abs(m.m33) < 1e-3f) {
            dest.set(m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13, m.m20, m.m21, m.m22, m.m23, m.m30, m.m31, m.m32, m.m33);
            return true;
        }
        return false;
    }
}
