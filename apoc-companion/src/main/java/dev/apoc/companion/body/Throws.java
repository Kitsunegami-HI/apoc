package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Squads;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.mobs.bandit.Throwing;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * What a companion throws in a fight (the lead, 2026-12-18: 自由开火时由各人的 AI 自己判断，身上有什么道具都可以看情况用；
 * 不往队友身上扔), from what she carries ({@link Carried}), as bandits do ({@code apoc-mobs}' {@link Throwing}: its tags,
 * {@code #apoc_mobs:grenades}, {@code #apoc_mobs:flashbangs} and {@code #apoc_mobs:smokes}, and its throws that come down
 * where they are meant to): a grenade at enemies dug in or bunched up; a flashbang at those she is about to close in on;
 * smoke to cover a retreat or a rescue. Only when the rule of engagement lets her fire (free fire; on her player's lead
 * once the fight has begun), never holding fire; and never where the burst would catch herself, one of her squad or a
 * squad player: by the thing's own radius, a flashbang's by how far its glare blinds (apoc-mobs' data, as for bandits).
 */
public final class Throws {
    public enum Kind {
        FRAG(Throwing.GRENADES, Lines.FRAG_OUT), FLASH(Throwing.FLASHBANGS, Lines.FLASH_OUT), SMOKE(Throwing.SMOKES, Lines.SMOKE_OUT);

        final TagKey<Item> tag;
        final String line;

        Kind(TagKey<Item> tag, String line) {
            this.tag = tag;
            this.line = line;
        }
    }

    /** How far off a grenade goes, and a flashbang (blocks); within this of each other, enemies are bunched up. */
    static final double FRAG_NEAR = 8, FRAG_FAR = 25, FLASH_NEAR = 5, FLASH_FAR = 25, TOGETHER = 4;
    /** How much further than its radius a burst is kept from a friend (blocks): it bounces and rolls. */
    static final double MARGIN = 1.5;
    /** Between her throws, and the squad's (ticks); how long one must have been out of her sight to be dug in. */
    static final int OWN_EVERY = 160, SQUAD_EVERY = 60, DUG_IN = 40;
    /** How far another mod's grenade (not apoc-gear's) harms. */
    static final double OTHER_GRENADE = 6;

    /** How far a thrown thing harms (blocks): a grenade's burst, a flashbang's glare. */
    public record Burst(double radius) {}

    private Throws() {}

    /**
     * What {@code stack}, thrown as {@code kind}, harms; null for nothing (smoke). A flashbang: how near it blinds, as
     * apoc-mobs' data has it for bandits ({@link Throwing#blindsWithin}); a grenade: its burst's radius (apoc-gear's), and a
     * margin for the way it bounces and rolls.
     */
    public static @Nullable Burst burst(ItemStack stack, Kind kind) {
        if (kind == Kind.FLASH) return new Burst(Throwing.blindsWithin(stack));
        if (stack.getItem() instanceof ThrowableOrdnanceItem item) {
            OrdnanceSpec spec = item.spec();
            if (spec.isDecoy() || spec.isSmokeOrGas() && spec != OrdnanceSpec.CS_GAS) return null;
            return new Burst(Math.max(3, spec.radius) + MARGIN);
        }
        return kind == Kind.FRAG ? new Burst(OTHER_GRENADE + MARGIN) : null;
    }

    /**
     * Whether a burst at {@code at} would catch one of {@code friends} (their eyes): within its reach, wherever they are, as
     * the bandits keep theirs (a wall between is no matter).
     */
    public static boolean catches(Vec3 at, @Nullable Burst burst, List<Vec3> friends) {
        if (burst == null) return false;
        for (Vec3 f : friends) if (f.distanceTo(at) <= burst.radius()) return true;
        return false;
    }

    /** Whether her player's rule lets her throw now: free fire; on his lead once the fight has begun; never holding fire. */
    public static boolean allowed(CompanionEntity her, SquadBrain brain, long now) {
        if (her.getOwnerUUID() == null) return false;
        Engagement rule = Squads.orders(her.getOwnerUUID()).engagement();
        return rule == Engagement.FREE_FIRE || rule == Engagement.ON_MY_LEAD && brain.released(her.getOwnerUUID(), now);
    }

    /** Whether she carries something of {@code kind} to throw. */
    public static boolean carries(CompanionEntity her, Kind kind) {
        return slot(Carried.of(her), kind) >= 0;
    }

    /** The slot of what she carries of {@code kind}; -1 for none. */
    public static int slot(IItemHandler carried, Kind kind) {
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            if (!s.isEmpty() && s.is(kind.tag) && s.getItem() instanceof ProjectileItem) return i;
        }
        return -1;
    }

    /**
     * Smoke the brain asked her for (a retreat, a rescue), if the rule lets her and the squad has not just thrown: thrown,
     * or let go if she has none left. Whether she threw it.
     */
    public static boolean askedSmoke(CompanionEntity her, SquadBrain brain, long now) {
        Vec3 at = brain.smokeFor(her.getUUID());
        if (at == null || !allowed(her, brain, now) || now - brain.board().threwAt() < SQUAD_EVERY) return false;
        if (!carries(her, Kind.SMOKE)) {
            brain.smoked(her.getUUID());
            return false;
        }
        boolean threw = throwAt(her, brain, Kind.SMOKE, at, now) != null;
        if (threw) brain.smoked(her.getUUID());
        return threw;
    }

    /** Her squad's eyes: its players' and its companions', hers too. */
    public static List<Vec3> friends(CompanionEntity her, SquadBrain brain) {
        List<Vec3> out = new ArrayList<>();
        for (ServerPlayer p : brain.players()) out.add(p.getEyePosition());
        for (CompanionEntity c : brain.members()) out.add(c.getEyePosition());
        if (!brain.members().contains(her)) out.add(her.getEyePosition());
        return out;
    }

    /**
     * She throws something of {@code kind} from what she carries to come down at {@code at}, if it can be thrown there and
     * where it would come down catches none of her squad. What she threw; null if she did not throw.
     */
    public static @Nullable Projectile throwAt(CompanionEntity her, SquadBrain brain, Kind kind, Vec3 at, long now) {
        if (dev.apoc.companion.brain.FireControl.silent(her)) return null;
        IItemHandler carried = Carried.of(her);
        int slot = slot(carried, kind);
        if (slot < 0) return null;
        Burst burst = burst(carried.getStackInSlot(slot), kind);
        List<Vec3> friends = friends(her, brain);
        return throwAt(her, brain, kind, at, now, lands -> !catches(lands, burst, friends));
    }

    /**
     * She throws something of {@code kind} from what she carries to come down at {@code at}, if it can be thrown there and
     * {@code safe} lets it come down where it would. What she threw; null if she did not throw.
     */
    public static @Nullable Projectile throwAt(CompanionEntity her, SquadBrain brain, Kind kind, Vec3 at, long now, java.util.function.Predicate<Vec3> safe) {
        if (dev.apoc.companion.brain.FireControl.silent(her)) return null;
        IItemHandler carried = Carried.of(her);
        int slot = slot(carried, kind);
        if (slot < 0) return null;
        ItemStack item = carried.getStackInSlot(slot);
        Level level = her.level();
        Vec3 eye = her.getEyePosition();
        Projectile thrown = ((ProjectileItem) item.getItem()).asProjectile(level, eye, item.copyWithCount(1), Direction.UP);
        Vec3 aimed = Throwing.landing(at, 0.4 + 0.02 * eye.distanceTo(at), her.getRandom());
        Vec3 velocity = Throwing.solve(level, her, eye, aimed, thrown.getGravity());
        if (velocity == null) {
            thrown.discard();
            return null;
        }
        Throwing.Flight flight = Throwing.fly(level, her, eye, velocity, aimed.y, thrown.getGravity());
        Vec3 lands = flight == null ? aimed : flight.at();
        if (!safe.test(lands)) {
            thrown.discard();
            return null;
        }
        thrown.setOwner(her);
        thrown.setPos(eye);
        thrown.setDeltaMovement(velocity);
        if (!level.addFreshEntity(thrown)) {
            thrown.discard();
            return null;
        }
        carried.extractItem(slot, 1, false);
        Carried.flush(her);
        her.swing(InteractionHand.OFF_HAND);
        her.act(her.stance() == dev.apoc.companion.Doing.Stance.CROUCH ? "act_throw_crouch" : "act_throw", 16);
        her.say(kind.line);
        brain.board().threw(now);
        return thrown;
    }

    static boolean clear(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /** Whether {@code e}, seen at {@code at}, is out of her sight now: nothing of it in a line from her eyes. */
    static boolean hidden(CompanionEntity her, LivingEntity e, Vec3 at) {
        Vec3 eye = her.getEyePosition();
        return !clear(her.level(), eye, at.add(0, e.getBbHeight() * 0.65, 0)) && !clear(her.level(), eye, at.add(0, e.getBbHeight() * 0.9, 0));
    }

    /** How many of the {@code known} stand within {@link #TOGETHER} of {@code at}, it among them. */
    static int bunched(Vec3 at, List<Vec3> known) {
        int n = 0;
        for (Vec3 k : known) if (k.distanceTo(at) <= TOGETHER) n++;
        return n;
    }
}
