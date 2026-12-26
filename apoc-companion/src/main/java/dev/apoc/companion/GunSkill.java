package dev.apoc.companion;

import dev.apoc.companion.brain.Weapons;
import dev.apoc.companion.compat.tacz.TaczGuns;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * A companion's skill with the gun in her hand (lib 1.55.0 {@link Skills}; design doc: skills): each kind of gun by itself.
 * She aims by numbers where a player aims by hand, so it is those it changes: what the data has her shoot as
 * ({@link Marksmanship}), and how long she takes to begin and to reload. Of one who has not practised it, nothing is changed.
 */
public final class GunSkill {
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");

    private GunSkill() {}

    /** The skill with {@code gun}: a TaCZ gun's by its type (whatever scope is on it), a crossbow's a rifle's; null for none. */
    public static @Nullable ResourceLocation of(ItemStack gun) {
        if (TACZ) {
            try {
                String type = TaczGuns.type(gun);
                if (type != null) return ofType(type);
            } catch (LinkageError e) {
                // Another TaCZ than this was built against: by its class, below.
            }
        }
        return switch (Weapons.of(gun)) {
            case PISTOL -> Skills.PISTOL;
            case SMG -> Skills.SMG;
            case RIFLE -> Skills.RIFLE;
            case MARKSMAN -> Skills.SNIPER;
            case SHOTGUN -> Skills.SHOTGUN;
            case MG -> Skills.MACHINE_GUN;
            case LAUNCHER, NONE -> null;
        };
    }

    /** The skill with TaCZ's guns of {@code type}, as apoc-guns has it: a gun pack's own types are rifles. */
    static @Nullable ResourceLocation ofType(String type) {
        return switch (type) {
            case "pistol" -> Skills.PISTOL;
            case "smg" -> Skills.SMG;
            case "sniper", "dmr" -> Skills.SNIPER;
            case "shotgun" -> Skills.SHOTGUN;
            case "mg" -> Skills.MACHINE_GUN;
            case "rpg" -> null;
            default -> Skills.RIFLE;
        };
    }

    /** What her skill with the gun in her hand multiplies {@code what} by. */
    public static double times(CompanionEntity her, ResourceLocation what) {
        ResourceLocation skill = of(her.getMainHandItem());
        return skill == null ? 1 : Skills.get().times(her, skill, what);
    }

    /** {@code ticks} of a thing she does, by her skill at it: {@code what}. */
    public static int ticks(CompanionEntity her, int ticks, ResourceLocation what) {
        return Math.max(1, (int) Math.round(ticks * times(her, what)));
    }

    /** How she shoots the gun in her hand: {@code m}, as good as she has got at it. */
    public static Marksmanship with(CompanionEntity her, Marksmanship m) {
        ResourceLocation skill = of(her.getMainHandItem());
        if (skill == null || Skills.get().level(her, skill) == 0) return m;
        return with(m, what -> Skills.get().times(her, skill, what));
    }

    /** {@code m} with each number the skill changes so many times over. */
    static Marksmanship with(Marksmanship m, java.util.function.ToDoubleFunction<ResourceLocation> times) {
        Map<Marksmanship.Part, Integer> aim = new EnumMap<>(m.aim());
        aim.computeIfPresent(Marksmanship.Part.HEAD, (part, weight) -> (int) Math.round(weight * times.applyAsDouble(Skills.HEAD_AIM)));
        return new Marksmanship((float) (m.spread() * times.applyAsDouble(Skills.SPREAD)),
                (float) Math.max(1, m.first() * times.applyAsDouble(Skills.FIRST_SPREAD)),
                (float) (m.settle() * times.applyAsDouble(Skills.SETTLE_TIME)),
                (float) (m.burstClimb() * times.applyAsDouble(Skills.BURST_CLIMB)),
                m.targetMoving(),
                (float) Math.max(1, m.selfMoving() * times.applyAsDouble(Skills.MOVING_SPREAD)),
                m.suppressed(), m.wounded(), m.obscured(), aim,
                (float) (m.headWithin() * times.applyAsDouble(Skills.HEAD_RANGE)),
                (int) Math.round(m.raise() * times.applyAsDouble(Skills.RAISE_TIME)),
                m.burst(), m.pause(), m.range(), m.blindFire());
    }
}
