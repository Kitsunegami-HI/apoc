package dev.apoc.companion.rescue;

import dev.apoc.companion.squad.SquadConfig;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** One admission, independent of the lifetime of the bedside entity. Active supervision is never resumed by a load. */
public final class CarePlan {
    private static final int[] SECONDS = {60, 120, 90, 90};
    private static final int[] CREDIT = {4, 8, 6, 0};
    public final long episode, duration;
    public final boolean abandoned;
    private int stage, ticks;
    private boolean attending, assisted;
    private boolean right;
    int direction() { return right ? 32 : 0; }
    void look(boolean value) { right = value; }
    int quietSeconds;
    public boolean assisted() { return assisted; }

    /** Each phase accepts at most one optional contribution. The final second still belongs to the normal check. */
    void assist() {
        if (assisted || !attending) return;
        assisted = true;
        ticks = Math.min(required() - 20, ticks + 300);
    }
    int away;

    private CarePlan(long episode, long duration, boolean abandoned) {
        this.episode = episode;
        this.duration = Math.clamp(duration, 0L, 100_000L * 60_000);
        this.abandoned = abandoned;
    }

    public static CarePlan begin(boolean abandoned) {
        return new CarePlan(UUID.randomUUID().getMostSignificantBits(), SquadConfig.restMillis(), abandoned);
    }

    public int stage() { return stage; }
    public boolean attending() { return attending; }
    public void start() { attending = true; quietSeconds = 0; }
    public void pause() { attending = false; away = 0; }
    public int left() { return (required() - ticks + 19) / 20; }
    private int required() { return SECONDS[stage] * 20; }
    boolean advance(int elapsed) {
        ticks = Math.min(required(), ticks + elapsed);
        return ticks == required();
    }

    /** The caller owns validation and commits the stage and deadline in one server action. */
    long complete(long until, long now) {
        pause();
        ticks = 0;
        assisted = false;
        if (stage == SECONDS.length - 1) return now;
        return Math.max(now, until - duration * CREDIT[stage++] / 30);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putLong("episode", episode);
        tag.putLong("duration", duration);
        tag.putBoolean("abandoned", abandoned);
        tag.putBoolean("assisted", assisted);
        tag.putBoolean("right", right);
        tag.putInt("stage", stage);
        tag.putInt("ticks", ticks);
        return tag;
    }

    public static CarePlan load(CompoundTag tag) {
        var plan = new CarePlan(tag.getLong("episode"), tag.getLong("duration"), tag.getBoolean("abandoned"));
        plan.assisted = tag.getBoolean("assisted");
        plan.right = tag.getBoolean("right");
        plan.stage = Math.clamp(tag.getInt("stage"), 0, SECONDS.length - 1);
        plan.ticks = Math.clamp(tag.getInt("ticks"), 0, plan.required());
        return plan;
    }
}
