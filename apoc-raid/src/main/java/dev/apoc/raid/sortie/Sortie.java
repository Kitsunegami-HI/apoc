package dev.apoc.raid.sortie;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.Level;

/**
 * A player's sortie, kept on them ({@link Sorties#SORTIE}) from its start to its end, saved with them while it runs.
 *
 * @param id        the sortie's id: what intel picked up during it is stamped with
 * @param startedAt the overworld game time it started at
 * @param landing   where it started
 * @param kills     monsters and players the player killed during it
 */
public record Sortie(UUID id, long startedAt, GlobalPos landing, int kills) {
    /** No sortie. */
    public static final Sortie NONE = new Sortie(new UUID(0, 0), 0, GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), 0);

    public static final Codec<Sortie> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Sortie::id),
            Codec.LONG.fieldOf("started_at").forGetter(Sortie::startedAt),
            GlobalPos.CODEC.fieldOf("landing").forGetter(Sortie::landing),
            Codec.INT.optionalFieldOf("kills", 0).forGetter(Sortie::kills)
    ).apply(i, Sortie::new));

    public boolean active() {
        return !id.equals(NONE.id);
    }

    Sortie withKills(int kills) {
        return new Sortie(id, startedAt, landing, kills);
    }
}
