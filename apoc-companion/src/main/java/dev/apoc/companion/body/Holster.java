package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Guns;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.Sidearms;
import dev.apoc.lib.service.GunWear;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Her two guns, and going from one to the other (design doc: companions, squad AI, 副武器; the lead, 2026-12-19):
 * <ul>
 *   <li>Drawing her sidearm ({@link Sidearms#find}): it comes into her hand from where it lay, her primary goes where it was
 *   (written back to what she carries), and she plays its kind's draw clip ({@link Sidearms#DRAW}) for its time
 *   ({@link Sidearms#ticks}), firing nothing meanwhile. In a fight her fighting body has her draw it ({@link Fight}).</li>
 *   <li>Putting it away: its holster clip for its time; it goes back where it came from and her primary comes back to her
 *   hand; then her primary's draw clip.</li>
 *   <li>The gun in her hand worn out (lib {@code GunWear}: nothing left; it does not fire): she says so at once
 *   ({@link Lines#GUN_BROKEN}), once, and draws her sidearm for good: it is her gun from then on, as if her player had given
 *   it her. With none, she has said so all the same, and is as one out of rounds. Her sidearm worn out, she takes her
 *   primary back.</li>
 *   <li>On her sidearm in a fight, she takes her primary back once the threat has eased (nothing urgent for
 *   {@link Sidearms#EASED}) or her sidearm is spent (empty, nothing to load it with), if her primary is worth it (not worn
 *   out, and a round in it or for it, or a jam to clear): her fighting body reloads or clears it then, as ever. Out of a
 *   fight, at once. Her sidearm jammed, she clears it before she puts it away.</li>
 * </ul>
 * Where her primary is while she holds her sidearm is kept with her (saved with her). Gone from there, or her player
 * changing what is in her hands, she forgets it: the gun in her hand is her primary from then on.
 */
public final class Holster {
    enum Step { NONE, DRAW, HOLSTER }

    /** How often she looks for a sidearm to draw for good, her gun worn out (ticks). */
    public static final int LOOK = 10;

    private final CompanionEntity her;
    /** Where her primary is while she holds her sidearm ({@link Sidearms#OFF_HAND} or a slot of what she carries); NONE, in her hand. */
    private int primaryAt = Sidearms.NONE;
    private Step step = Step.NONE;
    private long until;
    /** When things were last urgent for her (game time). */
    private long urgentAt = Long.MIN_VALUE / 2;
    /** When she last started drawing or holstering a gun (game time). */
    private long lastSwitchTick = Long.MIN_VALUE / 2;
    /** Whether she has said the gun in her hand is worn out. */
    private boolean saidBroken;

    Holster(CompanionEntity her) {
        this.her = her;
    }

    /** Whether she holds her sidearm, her primary put away. */
    public boolean onSidearm() {
        return primaryAt != Sidearms.NONE;
    }

    /** Whether she is drawing a gun or putting one away now: it does not fire. */
    public boolean switching() {
        return step != Step.NONE;
    }

    /** Game time when she last began drawing or holstering a gun. */
    public long lastSwitchTick() {
        return lastSwitchTick;
    }

    /** Whether she can put her sidearm away for her primary now (sidearm not jammed, primary worth taking back). */
    public boolean canSwitchBack() {
        if (!onSidearm() || switching()) return false;
        ItemStack held = her.getMainHandItem();
        return !(GunWear.get().jammed(held) && !Guns.wornOut(held)) && worth(Sidearms.at(her, primaryAt));
    }

    /** Whether she is on her sidearm and the threat has eased long enough for the rules to return to her primary. */
    public boolean eased(long now) {
        return onSidearm() && now - urgentAt >= Sidearms.EASED;
    }

    /** Draws her sidearm now, if she has one she can fire and is not changing guns already. Whether she did. */
    public boolean draw(long now) {
        if (switching() || onSidearm()) return false;
        int at = Sidearms.find(her);
        if (at == Sidearms.NONE) return false;
        swap(at);
        primaryAt = at;
        urgentAt = now;
        begin(Step.DRAW, Sidearms.DRAW, now);
        return true;
    }

    /**
     * Puts her sidearm away and takes her primary back, its holster clip first; nothing if she is not on it, or changing
     * guns, or it is jammed and not worn out: she clears it first (in a fight in cover, out of one where she stands, as any
     * jam), so that none of hers is left jammed among what she carries, where she would never clear it.
     */
    public void back(long now) {
        if (!onSidearm() || switching()) return;
        ItemStack held = her.getMainHandItem();
        if (GunWear.get().jammed(held) && !Guns.wornOut(held)) return;
        begin(Step.HOLSTER, Sidearms.HOLSTER, now);
    }

    /** The gun in her hand is her primary from now on (her player has given her it, or her own is worn out). */
    public void forget() {
        primaryAt = Sidearms.NONE;
    }

    private boolean defending;
    void defending(boolean active) { defending = active; }

    /** A tick of hers (on her server, able to act): her clips run their time, and she sees to her guns as the class says. */
    public void tick(long now) {
        if (defending) return;
        if (step != Step.NONE) {
            if (now < until) return;
            if (step == Step.HOLSTER) {
                int at = primaryAt;
                primaryAt = Sidearms.NONE;
                step = Step.NONE;
                // Her primary gone from where it was: the gun in her hand is hers now.
                if (Guns.firearm(Sidearms.at(her, at)) == null) return;
                swap(at);
                begin(Step.DRAW, Sidearms.DRAW, now);
                return;
            }
            step = Step.NONE;
        }
        if (onSidearm() && Guns.firearm(Sidearms.at(her, primaryAt)) == null) forget();
        SquadBrain brain = SquadBrains.of(her);
        boolean fight = brain != null && brain.fighting();
        if (fight && Sidearms.urgent(her, brain.board().known(), now)) urgentAt = now;
        ItemStack held = her.getMainHandItem();
        if (Guns.firearm(held) != null && Guns.wornOut(held)) {
            if (!saidBroken) {
                saidBroken = true;
                her.say(Lines.GUN_BROKEN);
            }
            if (onSidearm()) back(now);
            else if ((now + her.getId()) % LOOK == 0 && draw(now)) forget();
            return;
        }
        saidBroken = false;
        if (!onSidearm()) return;
        if (!fight) {
            back(now);
            return;
        }
        if ((now + her.getId()) % 5 != 0) return;
        boolean spent = !Guns.loaded(held) && !Guns.hasRounds(her, held);
        boolean directed = dev.apoc.companion.brain.TacticalDirective.active(her, now) != null;
        if (((!directed && now - urgentAt >= Sidearms.EASED) || spent) && worth(Sidearms.at(her, primaryAt))) back(now);
    }

    /** Whether her primary is worth taking back: not worn out, and a round in it or for it, or a jam to clear. */
    private boolean worth(ItemStack primary) {
        return Guns.firearm(primary) != null && !Guns.wornOut(primary)
                && (GunWear.get().jammed(primary) || Guns.loaded(primary) || Guns.hasRounds(her, primary));
    }

    /** The gun in her hand and what is at {@code at} change places; her fighting body hears of it. */
    void swap(int at) {
        ItemStack held = her.getMainHandItem(), there = Sidearms.at(her, at);
        her.setItemSlot(EquipmentSlot.MAINHAND, there);
        Sidearms.put(her, at, held);
        Carried.flush(her);
        her.body().fight().switched();
    }

    /** Her clip of {@code clip} for the gun in her hand now, for its time. */
    private void begin(Step s, String clip, long now) {
        ItemStack gun = her.getMainHandItem();
        int ticks = Sidearms.ticks(gun);
        step = s;
        until = now + ticks;
        lastSwitchTick = now;
        her.act(clip + Sidearms.kind(gun), ticks);
    }

    /** Where her primary is, if on her sidearm, into her saved data. */
    public void save(CompoundTag tag) {
        if (onSidearm()) tag.putInt("primary_at", primaryAt);
    }

    /** Where her primary is, from her saved data. */
    public void load(CompoundTag tag) {
        primaryAt = tag.contains("primary_at") ? tag.getInt("primary_at") : Sidearms.NONE;
        step = Step.NONE;
    }

    /** For tests' messages. */
    public String describe() {
        return "holster " + step + " primary at " + (onSidearm() ? primaryAt : "hand") + " urgent " + urgentAt;
    }
}
