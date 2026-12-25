package dev.apoc.trade.commission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.trade.commission.CommissionCheck.Ground;
import dev.apoc.trade.commission.CommissionCheck.Node;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What {@link CommissionCheck} finds, and that it finds nothing where nothing is wrong. */
class CommissionCheckTest {
    private static final Map<String, Ground> PLACES = Map.of("bunker", new Ground(Set.of("booth"), true));

    private static Node node(Optional<String> pool, Optional<String> place, Set<String> after, Set<String> spots) {
        return new Node("guild", pool, place, after, after, Map.of(), spots);
    }

    private static Node after(String... others) {
        return node(Optional.empty(), Optional.empty(), Set.of(others), Set.of());
    }

    private static List<String> problems(Map<String, Node> commissions) {
        return CommissionCheck.problems(commissions, PLACES, Set.of("daily"), Map.of("guild", 4));
    }

    @Test
    void nothingIsWrongWithThese() {
        assertEquals(List.of(), problems(Map.of("a", after(), "b", after("a"), "c", after("a", "b"),
                "d", node(Optional.of("daily"), Optional.of("bunker"), Set.of(), Set.of("booth", "inside")))));
    }

    @Test
    void whatIsNotThereIsNamed() {
        assertEquals(List.of("a: no pool weekly", "a: no commission z"), problems(Map.of("a", node(Optional.of("weekly"), Optional.empty(), Set.of("z"), Set.of()))));
        assertEquals(List.of("a: no place tower"), problems(Map.of("a", node(Optional.empty(), Optional.of("tower"), Set.of(), Set.of("booth")))));
        assertEquals(List.of("a: bunker has no spot attic, only [booth]"), problems(Map.of("a", node(Optional.empty(), Optional.of("bunker"), Set.of(), Set.of("attic")))));
        assertEquals(List.of("a: no faction guild"), CommissionCheck.problems(Map.of("a", after()), PLACES, Set.of(), Map.of()));
        assertEquals(1, CommissionCheck.problems(Map.of(), Map.of("house", new Ground(Set.of("attic"), false)), Set.of(), Map.of()).size());
    }

    @Test
    void trustIsOfAFactionAndALevelItHas() {
        Node wants = new Node("guild", Optional.empty(), Optional.empty(), Set.of(), Set.of(), Map.of("guild", 4, "gild", 2), Set.of());
        assertEquals(List.of("a: no faction gild to trust anybody"), problems(Map.of("a", wants)));
        wants = new Node("guild", Optional.empty(), Optional.empty(), Set.of(), Set.of(), Map.of("guild", 5), Set.of());
        assertEquals(List.of("a: trust 5 of guild, which has 4 levels"), problems(Map.of("a", wants)));
    }

    @Test
    void thoseThatWaitForEachOtherAreFoundOnce() {
        assertEquals(List.of("waiting for each other: a -> b -> c -> a"), problems(Map.of("a", after("b"), "b", after("c"), "c", after("a"), "d", after("a"))));
        assertEquals(List.of("waiting for each other: a -> a"), problems(Map.of("a", after("a"))));
    }
}
