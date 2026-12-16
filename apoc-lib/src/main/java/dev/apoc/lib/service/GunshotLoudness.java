package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.entity.Entity;

/**
 * How loud the shot a shooter has just fired out of one of TaCZ's guns is, as a share of an ordinary one: a subsonic
 * round's is half. Provided by apoc-guns, which knows which round each of TaCZ's shots was; apoc-raid has such a gunshot
 * heard that much less far. A shot is told for the tick it was fired in, as TaCZ says it went off; of someone who has fired
 * nothing of TaCZ's in that tick, and without a provider, it is 1. It goes by shooter and tick, so ask it of TaCZ's shots
 * alone: another mod's shot in the same tick as a subsonic one would be told as half. On the server. Lib 1.21.0.
 */
public interface GunshotLoudness {
    /** How loud the shot {@code shooter} has just fired is, as a share of an ordinary one. */
    double of(Entity shooter);

    GunshotLoudness ABSENT = shooter -> 1;
    ServiceKey<GunshotLoudness> KEY = new ServiceKey<>(ApocLib.id("gunshot_loudness"), GunshotLoudness.class, ABSENT);

    static GunshotLoudness get() {
        return ApocServices.get(KEY);
    }
}
