package dev.apoc.map.compat.distanthorizons;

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
import com.mojang.logging.LogUtils;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * Distant Horizons, through its public API only (compiled against its API jar; nothing of it is bundled, no mixin, its
 * config untouched). Loaded only when DH is there: callers check {@code ModList} first.
 *
 * <p>DH draws its terrain into its own colour and depth textures with its own projection, then copies only the colour
 * into the picture, so the world's depth still reads "sky" where DH drew. The far view therefore reads DH's depth texture
 * and compares distances per pixel: whichever is nearer shows. Two of DH's events are used: before it draws (its
 * projection for this frame) and after it has copied its colour in (the moment the far view composites when no shader
 * pack is on: DH's terrain is in the picture, vanilla's terrain not yet).
 */
public final class DhCompat {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static volatile boolean projectionKnown;
    private static volatile float nearPlane, farPlane;

    private DhCompat() {}

    /** Listens to DH's render events; {@code afterRender} runs on the render thread each time DH has drawn a frame. */
    public static void init(Runnable afterRender) {
        DhApi.events.bind(DhApiBeforeRenderEvent.class, new DhApiBeforeRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                // A shader pack's shadow pass also comes through here, with an orthographic projection: keep only the
                // perspective one the picture is drawn with (the shadow pass runs first, so the last one wins).
                if (toJoml(event.value.dhProjectionMatrix, PROJECTION)) {
                    nearPlane = event.value.nearClipPlane;
                    farPlane = event.value.farClipPlane;
                    projectionKnown = true;
                }
            }
        });
        DhApi.events.bind(DhApiAfterRenderEvent.class, new DhApiAfterRenderEvent() {
            @Override
            public void afterRender(DhApiEventParam<Void> event) {
                afterRender.run();
            }
        });
        LOG.info("apoc-map: Distant Horizons {} (API {}.{}) found; the far view gives way to its terrain where it is nearer",
                DhApi.getModVersion(), DhApi.getApiMajorVersion(), DhApi.getApiMinorVersion());
    }

    /** DH's depth texture (GL name), or 0 when DH cannot say. */
    public static int depthTexture() {
        IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
        if (proxy == null) return 0;
        DhApiResult<Integer> r = proxy.getDhDepthTextureGlId();
        return r != null && r.success && r.payload != null ? r.payload : 0;
    }

    /** DH's projection for this frame into {@code dest}; false until DH has drawn once. */
    public static boolean projection(Matrix4f dest) {
        if (!projectionKnown) return false;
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
        if (!projectionKnown || !(near > 0) || !(far > near)) return false;
        dest.setPerspective(2 * (float) Math.atan(1 / world.m11()), world.m11() / world.m00(), near, far);
        return true;
    }

    /** Whether DH's depth runs 1 near to 0 far. */
    public static boolean reverseZ() {
        IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
        return proxy != null && proxy.getDepthDirection() == EDhApiDepthDirection.REVERSE_Z;
    }

    /** Whether DH's clip-space depth runs 0 to 1 rather than -1 to 1. */
    public static boolean zeroToOne() {
        IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
        return proxy != null && proxy.getDepthRange() == EDhApiDepthRange.ZERO_TO_POS_ONE;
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
