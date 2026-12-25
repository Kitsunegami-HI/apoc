package dev.apoc.trade.commission;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.trade.compat.GunMods;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;

/**
 * What a gun is to be: one handed in ({@code gun}, the gunsmith's work), or the one a thing is done with
 * ({@code apoc_trade:holding}).
 *
 * <pre>{@code
 * {
 *   "id": "tacz:m4a1",
 *   "attachments": {"scope": "tacz:scope_acog_ta31", "muzzle": ["tacz:muzzle_silencer_mirage", "tacz:muzzle_silencer_ursus"], "grip": true},
 *   "magazine": 40
 * }
 * }</pre>
 *
 * Every field is optional, but there must be one:
 * <ul>
 *   <li>{@code id}: which gun, or a list of those that will do;</li>
 *   <li>{@code kind}: what sort, by its gun pack: {@code pistol}, {@code smg}, {@code rifle}, {@code dmr}, {@code sniper},
 *   {@code shotgun}, {@code mg}, {@code rpg};</li>
 *   <li>{@code attachments}: by where it goes ({@code scope}, {@code muzzle}, {@code stock}, {@code grip}, {@code laser},
 *   {@code extended_mag}): which, a list of those that will do, {@code true} for any or {@code false} for none;</li>
 *   <li>{@code magazine}: how many rounds it takes at least, with the magazine it has.</li>
 * </ul>
 * Guns are TaCZ's; without it nothing is one, and no gun will do.
 */
public record GunSpec(List<ResourceLocation> ids, Optional<String> kind, Map<String, Fitting> attachments, int magazine) {
    /** What is to be fitted in one place: one of {@code any}; with none named, anything ({@code fitted}) or nothing. */
    public record Fitting(boolean fitted, List<ResourceLocation> any) {
        static final Codec<Fitting> CODEC = Codec.either(Codec.BOOL, oneOrMore(ResourceLocation.CODEC)).xmap(
                e -> e.map(b -> new Fitting(b, List.of()), ids -> new Fitting(true, ids)),
                f -> f.any.isEmpty() ? Either.left(f.fitted) : Either.right(f.any));

        boolean fits(Optional<ResourceLocation> has) {
            return fitted ? has.isPresent() && (any.isEmpty() || any.contains(has.get())) : has.isEmpty();
        }
    }

    /** Where attachments go, as TaCZ calls the places. */
    public static final List<String> WHERE = List.of("scope", "muzzle", "stock", "grip", "laser", "extended_mag");

    /** What sorts of guns there are, as TaCZ calls them. */
    public static final List<String> KINDS = List.of("pistol", "smg", "rifle", "dmr", "sniper", "shotgun", "mg", "rpg");

    private static final Codec<String> KIND = Codec.STRING.validate(s -> KINDS.contains(s) ? DataResult.success(s)
            : DataResult.error(() -> "a gun is one of " + KINDS + ", not " + s));
    private static final Codec<String> PLACE = Codec.STRING.validate(s -> WHERE.contains(s) ? DataResult.success(s)
            : DataResult.error(() -> "attachments go in " + WHERE + ", not in " + s));

    public static final Codec<GunSpec> CODEC = RecordCodecBuilder.<GunSpec>create(i -> i.group(
            oneOrMore(ResourceLocation.CODEC).optionalFieldOf("id", List.of()).forGetter(GunSpec::ids),
            KIND.optionalFieldOf("kind").forGetter(GunSpec::kind),
            Codec.unboundedMap(PLACE, Fitting.CODEC).optionalFieldOf("attachments", Map.of()).forGetter(GunSpec::attachments),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("magazine", 0).forGetter(GunSpec::magazine)
    ).apply(i, GunSpec::new)).validate(s -> s.ids.isEmpty() && s.kind.isEmpty() && s.attachments.isEmpty() && s.magazine == 0
            ? DataResult.error(() -> "a gun of no kind at all: say its id, kind, attachments or magazine") : DataResult.success(s));

    static <T> Codec<List<T>> oneOrMore(Codec<T> one) {
        return Codec.withAlternative(someOf(one), one, List::of);
    }

    /** A list that is not empty. Not {@code listOf(1, …)}: of a mistake in the only thing in it that says the list is too short. */
    static <T> Codec<List<T>> someOf(Codec<T> one) {
        return one.listOf().validate(l -> l.isEmpty() ? DataResult.error(() -> "a list of nothing") : DataResult.success(l));
    }

    /**
     * A gun as it is.
     *
     * @param kind        what sort its gun pack says it is
     * @param attachments what is fitted, by where; nothing where nothing is
     * @param magazine    how many rounds it takes with the magazine it has
     */
    public record Build(ResourceLocation id, String kind, Map<String, ResourceLocation> attachments, int magazine) {}

    public boolean test(ItemStack stack) {
        return GunMods.build(stack).filter(this::test).isPresent();
    }

    public boolean test(Build gun) {
        if (!ids.isEmpty() && !ids.contains(gun.id())) return false;
        if (kind.isPresent() && !kind.get().equals(gun.kind())) return false;
        if (gun.magazine() < magazine) return false;
        return attachments.entrySet().stream().allMatch(e -> e.getValue().fits(Optional.ofNullable(gun.attachments().get(e.getKey()))));
    }

    /** What it is called: the gun's name, or what sort. */
    public Component name() {
        if (!ids.isEmpty()) return or(ids.stream().map(GunMods::gunName).toList());
        return kind.<Component>map(k -> Component.translatableWithFallback("apoc_trade.gun.kind." + k, k)).orElseGet(() -> Component.translatable("apoc_trade.gun.any"));
    }

    /** All of it in words: the gun, then what it is to have. */
    public Component describe() {
        MutableComponent text = Component.empty().append(name());
        for (Map.Entry<String, Fitting> e : new TreeMap<>(attachments).entrySet()) {
            Component where = Component.translatable("apoc_trade.gun.where." + e.getKey());
            Fitting f = e.getValue();
            // Each choice on a line of its own: a line that wraps loses its indent.
            Component what = !f.any.isEmpty() ? join(f.any.stream().map(GunMods::attachmentName).toList(), "apoc_trade.gun.or")
                    : Component.translatable(f.fitted ? "apoc_trade.gun.fitted" : "apoc_trade.gun.bare");
            text.append(Component.translatable("apoc_trade.gun.with", where, what));
        }
        if (magazine > 0) text.append(Component.translatable("apoc_trade.gun.magazine", magazine));
        return text;
    }

    static Component or(List<Component> names) {
        return join(names, "apoc_trade.or");
    }

    static Component and(List<Component> names) {
        return join(names, "apoc_trade.and");
    }

    private static Component join(List<Component> names, String between) {
        MutableComponent text = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) text.append(Component.translatable(between));
            text.append(names.get(i));
        }
        return text;
    }
}
