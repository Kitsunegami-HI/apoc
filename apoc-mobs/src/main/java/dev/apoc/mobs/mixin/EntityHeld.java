package dev.apoc.mobs.mixin;

import dev.apoc.mobs.entity.Held;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** What an entity knows of those who hold it, and the one place its own movement passes through on either side. */
@Mixin(Entity.class)
public abstract class EntityHeld implements Held {
    @Shadow public int tickCount;
    /** How many have said so in the tick {@link #apoc_mobs$gripped}, and how many did in the one before it. */
    @Unique private int apoc_mobs$now, apoc_mobs$before;
    @Unique private int apoc_mobs$gripped = Integer.MIN_VALUE;
    /** Where the chain it is on ends, how much it gives it, and in which tick that was last said. */
    @Unique private Vec3 apoc_mobs$to = Vec3.ZERO;
    @Unique private double apoc_mobs$slack;
    @Unique private int apoc_mobs$chainedAt = Integer.MIN_VALUE;

    @Override
    public void apoc_mobs$grip() {
        if (apoc_mobs$gripped != tickCount) {
            apoc_mobs$before = apoc_mobs$gripped == tickCount - 1 ? apoc_mobs$now : 0;
            apoc_mobs$now = 0;
            apoc_mobs$gripped = tickCount;
        }
        apoc_mobs$now++;
    }

    @Override
    public int apoc_mobs$holders() {
        // Some of them tick before it does and some after: until all have had their turn the tick before counts.
        if (apoc_mobs$gripped == tickCount) return Math.max(apoc_mobs$now, apoc_mobs$before);
        return apoc_mobs$gripped == tickCount - 1 ? apoc_mobs$now : 0;
    }

    @Override
    public void apoc_mobs$chain(Vec3 to, double slack) {
        apoc_mobs$to = to;
        apoc_mobs$slack = slack;
        apoc_mobs$chainedAt = tickCount;
    }

    @Override
    public boolean apoc_mobs$chained() {
        return apoc_mobs$chainedAt >= tickCount - 1;
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 apoc_mobs$drag(Vec3 by, MoverType type) {
        if (apoc_mobs$gripped >= tickCount - 1) {
            int holders = apoc_mobs$holders();
            if (holders > 0) by = Held.drag((Entity) (Object) this, type, by, holders);
        }
        return apoc_mobs$chained() ? Held.tether((Entity) (Object) this, type, by, apoc_mobs$to, apoc_mobs$slack) : by;
    }
}
