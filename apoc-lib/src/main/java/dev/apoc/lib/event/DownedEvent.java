package dev.apoc.lib.event;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Down, back up, or dead for good. apoc-medical posts these, for players and companions alike. What a downed player
 * may do is apoc-medical's call alone (its whitelist, through {@link PlayerActionEvent}); other mods need not check.
 * Server side, on the game bus.
 */
public abstract class DownedEvent extends Event {
    private final LivingEntity entity;

    protected DownedEvent(LivingEntity entity) {
        this.entity = entity;
    }

    public LivingEntity entity() {
        return entity;
    }

    public static class Down extends DownedEvent {
        private final DamageSource cause;

        public Down(LivingEntity entity, DamageSource cause) {
            super(entity);
            this.cause = cause;
        }

        public DamageSource cause() {
            return cause;
        }
    }

    public static class Revive extends DownedEvent {
        private final @Nullable Entity rescuer;

        /** @param rescuer who helped them up; null when they got up on their own (an adrenaline shot) */
        public Revive(LivingEntity entity, @Nullable Entity rescuer) {
            super(entity);
            this.rescuer = rescuer;
        }

        public @Nullable Entity rescuer() {
            return rescuer;
        }
    }

    /**
     * About to die for good (lib 1.26.0): apoc-medical has let a death go ahead (the downed or coma clock run out, a
     * killing blow while down, a direct death, a lethal wound hit again, or one that passes through, as {@code /kill}).
     * Posted inside the death, before anything else acts on it. Cancelled, it does not happen: the one dying is held
     * instead ({@code MedicalApi#isHeld}), lying where it is until a surgery kit or a surgery bed brings it round (a hired
     * companion's 待救). Not posted for those without a body, nor without apoc-medical.
     */
    public static class Dying extends DownedEvent implements ICancellableEvent {
        private final DamageSource cause;

        public Dying(LivingEntity entity, DamageSource cause) {
            super(entity);
            this.cause = cause;
        }

        public DamageSource cause() {
            return cause;
        }
    }

    /** Downed and not rescued in time, or finished off: final death, and now the corpse. */
    public static class Die extends DownedEvent {
        private final DamageSource cause;

        public Die(LivingEntity entity, DamageSource cause) {
            super(entity);
            this.cause = cause;
        }

        public DamageSource cause() {
            return cause;
        }
    }
}
