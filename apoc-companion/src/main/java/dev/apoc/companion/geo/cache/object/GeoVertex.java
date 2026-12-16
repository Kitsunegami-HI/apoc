// Adapted from GeckoLib 4.9.6 (https://github.com/bernie-g/geckolib, branch 1.21.1), under the MIT License,
// Copyright (c) 2026 GeckoLib; the licence is in GECKOLIB_LICENSE in this mod's resources. Changed: package renamed.
package dev.apoc.companion.geo.cache.object;

import org.joml.Vector3f;

/**
 * Vertex data holder
 *
 * @param position The position of the vertex
 * @param texU The texture U coordinate
 * @param texV The texture V coordinate
 */
public record GeoVertex(Vector3f position, float texU, float texV) {
	public GeoVertex(double x, double y, double z) {
		this(new Vector3f((float)x, (float)y, (float)z), 0, 0);
	}

	public GeoVertex withUVs(float texU, float texV) {
		return new GeoVertex(this.position, texU, texV);
	}
}