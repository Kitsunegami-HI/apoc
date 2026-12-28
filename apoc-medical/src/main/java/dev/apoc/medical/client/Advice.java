package dev.apoc.medical.client;

import dev.apoc.lib.service.Skills;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.PartRule;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What one who has dressed many wounds (lib 1.55.0 {@link Skills#DRESSING}) is told on the medical screen: what to use on a
 * wound, of what he carries, else of all there is; and that somebody is near an overdose. Told, and no more: he uses what he will.
 */
final class Advice {
    /** The levels it is told from. */
    static final int DRUGS = 5, OVERDOSE = 10;

    private Advice() {}

    static boolean from(int level, Player viewer) {
        return Skills.get().level(viewer, Skills.DRESSING) >= level;
    }

    /** What to use on {@code injury} on {@code part} (null: on the part, short of health with no wound on it), in a line; null for nothing there is. */
    static @Nullable Component on(Part part, @Nullable ResourceLocation injury, Player viewer) {
        Item carried = best(part, injury, Stream.concat(viewer.getInventory().items.stream(), viewer.getInventory().offhand.stream())
                .filter(stack -> !stack.isEmpty()).map(ItemStack::getItem).distinct().toList());
        if (carried != null) return Component.translatable("apoc_medical.screen.advice", carried.getDescription());
        Item any = best(part, injury, DrugSync.items());
        return any == null ? null : Component.translatable("apoc_medical.screen.advice.lacking", any.getDescription());
    }

    /** The mildest that does it, and of those the quickest; one that treats the wound before one that only holds it back. */
    private static @Nullable Item best(Part part, @Nullable ResourceLocation injury, Collection<Item> of) {
        return of.stream().map(item -> Map.entry(item, java.util.Optional.ofNullable(DrugSync.info(item))))
                .filter(e -> e.getValue().isPresent() && does(e.getValue().get(), part, injury) > 0)
                .min(Comparator.<Map.Entry<Item, java.util.Optional<DrugSync.Info>>>comparingInt(e -> -does(e.getValue().get(), part, injury))
                        .thenComparing(e -> e.getValue().get().tier()).thenComparingInt(e -> e.getValue().get().useTicks())
                        .thenComparing(e -> e.getKey().getDescriptionId()))
                .map(Map.Entry::getKey).orElse(null);
    }

    /** How well a drug does for it: 2 for one that treats it, 1 for one that holds it back, 0 for one that does not, or that costs something of itself. */
    private static int does(DrugSync.Info drug, Part part, @Nullable ResourceLocation injury) {
        PartRule rule = drug.rule();
        if (drug.note().isPresent() || rule.anywhere() || rule.prosthetic() || !rule.parts().isEmpty() && !rule.parts().contains(part)) return 0;
        // One that looks for no wound is there to give health back.
        if (injury == null) return Stream.of(rule.treats(), rule.seeks(), rule.cures()).allMatch(List::isEmpty) && !rule.stabilizes() ? 2 : 0;
        return rule.treats().contains(injury) || rule.cures().contains(injury) ? 2 : rule.seeks().contains(injury) ? 1 : 0;
    }
}
