package dev.apoc.mobs.ai.boat;

import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** From a quay, the shore or ice over the side of the boat that lies there, on which whom it is after is. Off her roof onto her deck it gets the same way. */
public class StepOverGoal extends OverSideGoal {
    /** How far from its body her side may be, in blocks, and how long it takes it, in ticks. */
    private static final double REACH = 1.5;
    private static final int TICKS = 10;
    /** How often one that is aboard asks whether it is on her roof, in ticks. */
    private static final int ASKS = 20;

    private boolean falls;

    public StepOverGoal(Infected mob) {
        super(mob);
    }

    @Override
    public boolean canUse() {
        boat = null;
        Entity after = mob.boards() ? Decks.after(mob) : null;
        if (after == null || !mob.onGround() || mob.isLying() || mob.repelledFrom() != null || mob.fuseBurns() || mob.level().getGameTime() < next) return false;
        if (mob.aboard() != null) {
            if ((mob.tickCount + mob.getId()) % ASKS > 1 || Decks.boats().way(mob, mob.position()).isPresent()) return false;
        } else if (Boats.near((ServerLevel) mob.level(), mob.position(), REACH + mob.getBbWidth() / 2) != after || !Decks.room(after, mob)) {
            return false;
        }
        if (Decks.boats().deck(after, mob).isEmpty()) return false;
        boat = after;
        return true;
    }

    @Override
    public void start() {
        super.start();
        falls = false;
    }

    @Override
    public void tick() {
        if (boat == null || done || comesDown()) return;
        Vec3 deck = Decks.boats().deck(boat, mob).orElse(null);
        falls |= struckOff() || deck == null;
        holds(1);
        if (falls) {
            fallsBack();
            return;
        }
        faces(deck);
        goesOver(deck, deck.y, TICKS);
    }
}
