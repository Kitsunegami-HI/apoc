package dev.apoc.gear.client.ordnance;

import dev.apoc.gear.ordnance.HazardZoneEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.NoopRenderer;

/** Visuals for {@link HazardZoneEntity} come from fire/smoke particles rather than geometry. */
public final class HazardZoneRenderer extends NoopRenderer<HazardZoneEntity> {
    public HazardZoneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(HazardZoneEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return false;
    }
}
