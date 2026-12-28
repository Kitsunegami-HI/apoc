package dev.apoc.mobs.ai.boat;

import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * One of the water at the side of a boat one walks about on, when somebody or something it is after is aboard: it hangs on, which
 * slows her, and claws whoever comes near the bulwark there; after a while it goes along her side to where there is deck, and
 * over. With one arm left it can hang there, not climb. The game's own boats are {@link dev.apoc.mobs.ai.water.GripGoal}'s.
 */
public class BoardGoal extends OverSideGoal {
    /** How near her hull it has to be to take hold, in blocks; and how far it gets in a tick, to her side and along it. */
    private static final double REACH = 1.2, PULLS = 0.5, SHUFFLES = 0.12;
    /** So far apart they hang, and so far it makes room for another in a tick. In blocks. */
    private static final double APART = 1, ROOM = 0.08;
    /** So near beside where it gets up on deck it climbs. */
    private static final double THERE = 0.3;
    /** How long the way over her side takes, how often it claws, and how often it asks who else is there. In ticks. */
    private static final int CLIMBS = 30, CLAWS = 40, ASKS = 10;

    private final WaterInfected mob;
    /** How long it has hung there. */
    private int held;
    private int claws;
    private boolean climbs, falls;
    private List<Infected> others = List.of();

    public BoardGoal(WaterInfected mob) {
        super(mob);
        this.mob = mob;
    }

    @Override
    public boolean canUse() {
        boat = null;
        if (!mob.boards() || !mob.isInWater() || mob.isArmless() || mob.repelledFrom() != null || mob.quiet() || mob.level().getGameTime() < next) return false;
        Entity after = Decks.after(mob);
        if (after == null || Boats.near((ServerLevel) mob.level(), mob.position(), REACH) != after || Decks.holders(after).size() >= MobsConfig.boatHolders()) return false;
        boat = after;
        return true;
    }

    /** It hangs on as long as it hears or feels anything, if that is not somewhere else; whom it felt may just be standing still. */
    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) return false;
        if (goingOver() || falls) return true;
        return !mob.isArmless() && mob.repelledFrom() == null && !mob.quiet() && (Decks.after(mob) == boat || mob.getTarget() == null && mob.lead() == null);
    }

    @Override
    public void start() {
        super.start();
        mob.setRising(false);
        mob.setClings(true);
        held = 0;
        claws = CLAWS / 2;
        climbs = falls = false;
        others = List.of();
    }

    @Override
    public void stop() {
        super.stop();
        mob.setClings(false);
        // It heard nothing more there: it does not come up for the same thing again.
        if (mob.quiet()) mob.dropLead();
    }

    @Override
    public void tick() {
        if (boat == null || done || comesDown()) return;
        if (struckOff()) {
            falls = true;
            mob.setClings(false);
        }
        holds(climbs || falls ? 1 : (float) MobsConfig.heldBoatSpeed());
        if (falls) {
            fallsBack();
        } else if (climbs) {
            climb();
        } else {
            hang();
            if (++held >= MobsConfig.boatHeldTicks() && held % ASKS == 0 && arms() == 2 && Decks.room(boat, mob) && Decks.boats().deck(boat, mob).isPresent()) {
                climbs = true;
                mob.setClings(false);
            }
        }
    }

    private void hang() {
        WalkableBoats boats = Decks.boats();
        if (held % ASKS == 0) others = Decks.holders(boat).stream().filter(o -> o != mob && ((WaterInfected) o).clings()).toList();
        Vec3 at = boats.side(boat, mob.position());
        for (Infected o : others) {
            Vec3 off = at.subtract(boats.side(boat, o.position())).multiply(1, 0, 1);
            if (off.length() >= APART) continue;
            // Where two took hold at the same place, the one goes to her bow and the other to her stern.
            if (off.length() < 0.01) off = Vec3.directionFromRotation(0, boat.getYRot()).scale(mob.getId() < o.getId() ? 1 : -1);
            at = boats.side(boat, at.add(off.normalize().scale(ROOM)));
        }
        Vec3 way = at.subtract(mob.position());
        goes(way.length() > PULLS ? way.normalize().scale(PULLS) : way);
        faces(boats.deck(boat, mob).orElse(boat.position()));
        if (--claws > 0) return;
        claws = CLAWS;
        LivingEntity one = Targets.touched(mob, MobsConfig.touch(), e -> Targets.fair(mob, e) && mob.canStrike(e));
        if (one == null) return;
        mob.setTarget(one);
        mob.stir();
        mob.doHurtTarget(one);
    }

    private void climb() {
        WalkableBoats boats = Decks.boats();
        Vec3 deck = boats.deck(boat, mob).orElse(null);
        if (deck == null) {
            falls = true;
            return;
        }
        faces(deck);
        if (!goingOver()) {
            Vec3 side = boats.side(boat, mob.position()), along = boats.side(boat, deck).subtract(side).multiply(1, 0, 1);
            if (along.length() > THERE) {
                double step = SHUFFLES * mob.pace();
                Vec3 on = boats.side(boat, side.add(along.normalize().scale(step)));
                // Where her side ends at a corner that is no further on: straight over to where it is to climb.
                if (on.distanceTo(side) < step / 10) on = mob.position().add(side.add(along).subtract(mob.position()).normalize().scale(step));
                goes(on.subtract(mob.position()));
                return;
            }
        }
        goesOver(deck, deck.y, CLIMBS);
    }
}
