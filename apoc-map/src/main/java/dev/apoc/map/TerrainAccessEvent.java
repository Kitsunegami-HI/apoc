package dev.apoc.map;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * A player's client asks for a shard of the terrain summary, surveyed or estimated (on {@code NeoForge.EVENT_BUS}, server
 * thread). Cancel it to refuse: the client then shows that shard as unknown. Nothing refuses by default; a mod that wants
 * the map only at a chart table, or only for surveyed regions, says so here.
 */
public class TerrainAccessEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    private final ResourceKey<Level> dimension;
    private final ShardPos shard;
    private final int lod;
    private final TerrainLayer layer;

    /** An ask for the surveyed summary. */
    public TerrainAccessEvent(ServerPlayer player, ResourceKey<Level> dimension, ShardPos shard, int lod) {
        this(player, dimension, shard, lod, TerrainLayer.SURVEYED);
    }

    public TerrainAccessEvent(ServerPlayer player, ResourceKey<Level> dimension, ShardPos shard, int lod, TerrainLayer layer) {
        this.player = player;
        this.dimension = dimension;
        this.shard = shard;
        this.lod = lod;
        this.layer = layer;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public ResourceKey<Level> getDimension() {
        return dimension;
    }

    public ShardPos getShard() {
        return shard;
    }

    /** The level of detail asked for (0 finest). */
    public int getLod() {
        return lod;
    }

    /** Surveyed (read from chunks that exist) or estimated (worked out from the world generator). */
    public TerrainLayer getLayer() {
        return layer;
    }
}
