package dev.apoc.guns.magazine;

import dev.apoc.guns.magazine.Magazine.Family;
import dev.apoc.guns.magazine.Magazine.Size;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * Which guns take magazines, of which family, and how many rounds each size of a family holds. Worked out from the guns
 * there are, so that a gun pack needs no data of its own; what data there is ({@link FeedData}) goes before that.
 *
 * <p>A size holds what the middle one of the family's guns does: the standard what the gun holds as it is, the extended
 * and the drum what it does with the smallest and the biggest of TaCZ's extended magazines. One that would hold no more
 * than the last there is not.
 */
public final class Capacities {
    /**
     * A gun, as its pack has it.
     *
     * @param rounds   what it holds
     * @param extended what it holds with each of TaCZ's extended magazines, from the smallest; empty for none
     * @param loops    whether it is loaded round by round: its script has a time for that
     * @param magazine whether it feeds from what it holds, rather than out of the inventory or a tank
     */
    public record Gun(ResourceLocation id, Family family, int rounds, List<Integer> extended, boolean loops, boolean magazine) {
        /** What it most likely is, if nobody says: one that can hold more with a bigger magazine has one that comes out. */
        boolean guess() {
            return magazine && !loops && !extended.isEmpty() && extended.getLast() > rounds;
        }
    }

    public static final Capacities NONE = new Capacities(List.of(), List.of(), List.of());

    private final Map<ResourceLocation, Family> guns = new HashMap<>();
    private final Map<Family, int[]> families = new HashMap<>();

    public Capacities(Iterable<Gun> all, Iterable<FeedData.Guns> said, Iterable<FeedData.Sizes> sizes) {
        Map<Family, List<Gun>> byFamily = new HashMap<>();
        for (Gun gun : all) {
            Family family = gun.family;
            boolean takes = gun.guess();
            for (FeedData.Guns guns : said) {
                if (!guns.guns().contains(gun.id)) continue;
                takes = guns.magazine() && gun.magazine;
                family = new Family(family.ammo(), guns.kind().orElse(family.kind()));
            }
            if (!takes) continue;
            guns.put(gun.id, family);
            byFamily.computeIfAbsent(family, f -> new ArrayList<>()).add(gun);
        }
        byFamily.forEach((family, of) -> {
            int standard = middle(of.stream().map(Gun::rounds).toList());
            int extended = middle(of.stream().map(gun -> gun.extended.isEmpty() ? gun.rounds : gun.extended.getFirst()).toList());
            int drum = middle(of.stream().map(gun -> gun.extended.isEmpty() ? gun.rounds : gun.extended.getLast()).toList());
            families.put(family, new int[] {standard, extended > standard ? extended : 0, drum > Math.max(standard, extended) ? drum : 0});
        });
        for (FeedData.Sizes s : sizes) {
            int[] holds = families.get(new Family(s.ammo(), s.kind()));
            if (holds == null) continue;
            s.standard().ifPresent(n -> holds[0] = n);
            s.extended().ifPresent(n -> holds[1] = n);
            s.drum().ifPresent(n -> holds[2] = n);
        }
    }

    /** The middle of them; of two, the bigger. */
    private static int middle(List<Integer> numbers) {
        return numbers.stream().sorted().skip(numbers.size() / 2).findFirst().orElseThrow();
    }

    /** The family of magazines a gun takes; empty if it takes none. */
    public Optional<Family> of(ResourceLocation gun) {
        return Optional.ofNullable(guns.get(gun));
    }

    /** How many rounds a magazine holds; 0 if there is no such one. */
    public int holds(Magazine magazine) {
        int[] holds = families.get(magazine.family());
        return holds == null ? 0 : holds[magazine.size().ordinal()];
    }

    /** Whether there are magazines of {@code family}: any size of it that holds anything. */
    public boolean has(Family family) {
        int[] holds = families.get(family);
        return holds != null && Arrays.stream(holds).anyMatch(n -> n > 0);
    }

    /** The magazines there are. */
    public List<Magazine> all() {
        List<Magazine> all = new ArrayList<>();
        families.forEach((family, holds) -> {
            for (Size size : Size.values()) if (holds[size.ordinal()] > 0) all.add(new Magazine(family, size));
        });
        return all;
    }

    /** The size a magazine that was {@code was} is, of {@code family}, with {@code rounds} in it: the same if that holds them, else as {@link #sizeFor(Family, int)}. */
    public Size sizeFor(Family family, Size was, int rounds) {
        int holds = holds(new Magazine(family, was));
        return holds > 0 && holds >= rounds ? was : sizeFor(family, rounds);
    }

    /** The smallest of a family that holds {@code rounds}, or the biggest there is. */
    public Size sizeFor(Family family, int rounds) {
        Size biggest = Size.STANDARD;
        for (Size size : Size.values()) {
            int holds = holds(new Magazine(family, size));
            if (holds == 0) continue;
            biggest = size;
            if (holds >= rounds) return size;
        }
        return biggest;
    }
}
