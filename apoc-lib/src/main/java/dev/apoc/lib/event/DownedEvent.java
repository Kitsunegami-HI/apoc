package dev.apoc.lib.event;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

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
