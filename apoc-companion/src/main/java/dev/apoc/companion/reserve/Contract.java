package dev.apoc.companion.reserve;

import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * One reserve operator's contract: what she was taken on as, and her part in the sortie she is on ({@link Merits}). Kept with
 * the hires while she lives, and with her body after.
 */
public final class Contract {
    private final ResourceLocation rank, kit;
    /** The sortie she is on; null for none. */
    private @Nullable UUID sortie;
    /** How long she has been on it by her captain's side, in ticks. */
    private int ticks;
    /** What she had her part in bringing down on it ({@link Merits#worth}). */
    private double score;
    /** What hurt her on it: her own side, and all else. */
    private float friendly, foe;

    public Contract(ResourceLocation rank, ResourceLocation kit) {
        this.rank = rank;
        this.kit = kit;
    }

    public ResourceLocation rank() {
        return rank;
    }

    public ResourceLocation kit() {
        return kit;
    }

    public boolean out() {
        return sortie != null;
    }

    public int ticks() {
        return ticks;
    }

    public double score() {
        return score;
    }

    void begin(UUID sortie) {
        this.sortie = sortie;
        ticks = 0;
        score = 0;
        friendly = foe = 0;
    }

    void end() {
        sortie = null;
    }

    void served(int ticks) {
        this.ticks += ticks;
    }

    void fought(double worth) {
        score += worth;
    }

    void hurt(float amount, boolean friend) {
        if (friend) friendly += amount;
        else foe += amount;
    }

    /** She was finished off by her own side. */
    void betray() {
        friendly = Float.MAX_VALUE;
    }

    /** Whether her own side did a good part of what brought her down: a third of it, and no mere graze. */
    public boolean betrayed() {
        return friendly >= 3 && friendly * 2 >= foe;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("rank", rank.toString());
        tag.putString("kit", kit.toString());
        if (sortie != null) tag.putUUID("sortie", sortie);
        tag.putInt("ticks", ticks);
        tag.putDouble("score", score);
        tag.putFloat("friendly", friendly);
        tag.putFloat("foe", foe);
        return tag;
    }

    public static Optional<Contract> load(CompoundTag tag) {
        ResourceLocation rank = ResourceLocation.tryParse(tag.getString("rank")), kit = ResourceLocation.tryParse(tag.getString("kit"));
        if (rank == null || kit == null || rank.getPath().isEmpty() || kit.getPath().isEmpty()) return Optional.empty();
        Contract c = new Contract(rank, kit);
        c.sortie = tag.hasUUID("sortie") ? tag.getUUID("sortie") : null;
        c.ticks = tag.getInt("ticks");
        c.score = tag.getDouble("score");
        c.friendly = tag.getFloat("friendly");
        c.foe = tag.getFloat("foe");
        return Optional.of(c);
    }
}
