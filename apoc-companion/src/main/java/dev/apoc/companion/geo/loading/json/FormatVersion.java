// Adapted from GeckoLib 4.9.6 (https://github.com/bernie-g/geckolib, branch 1.21.1), under the MIT License,
// Copyright (c) 2026 GeckoLib; the licence is in GECKOLIB_LICENSE in this mod's resources. Changed: package renamed.
package dev.apoc.companion.geo.loading.json;

import com.google.gson.annotations.SerializedName;

/**
 * Geo format version enum, mostly just used in deserialization at startup
 */
public enum FormatVersion {
	@SerializedName("1.12.0") V_1_12_0,
	@SerializedName("1.14.0") V_1_14_0,
	@SerializedName("1.21.0") V_1_21_0
}
