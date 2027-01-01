package dev.apoc.trade.commission;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.trade.place.Place;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.fml.ModList;

/**
 * One thing a {@link Commission} asks for, by its {@code type}. What every one of them may say besides is in
 * {@link Common}: where ({@code at}), on what conditions ({@code when}), and in what words ({@code text}).
 */
public sealed interface Goal {
    Codec<Goal> CODEC = Codec.STRING.partialDispatch("type", goal -> DataResult.success(goal.type()), type -> switch (type) {
        case "visit" -> DataResult.success(Visit.CODEC);
        case "inspect", "mark" -> DataResult.success(Work.codec(type));
        case "fetch" -> DataResult.success(Fetch.CODEC);
        case "kill" -> DataResult.success(Kill.CODEC);
        case "deliver" -> DataResult.success(Deliver.CODEC);
        case "gun" -> DataResult.success(Gun.CODEC);
        case "advancement" -> DataResult.success(Advance.CODEC);
        case "bring_home" -> DataResult.success(BringHome.CODEC);
        default -> DataResult.error(() -> "no such goal: " + type);
    });

    /**
     * What any goal may say.
     *
     * @param at   a spot of the commission's {@link Place}, or {@link Place#INSIDE} for all of it
     * @param when conditions, all of which must hold as it is done ({@link When})
     * @param text said instead of what the game would put together itself
     */
    record Common(Optional<String> at, List<Condition> when, Optional<Component> text) {
        static final MapCodec<Common> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.optionalFieldOf("at").forGetter(Common::at),
                Condition.CODEC.listOf().optionalFieldOf("when", List.of()).forGetter(Common::when),
                ComponentSerialization.CODEC.optionalFieldOf("text").forGetter(Common::text)
        ).apply(i, Common::new));
        /** Of a goal that means nothing without a place. */
        static final MapCodec<Common> SOMEWHERE = CODEC.validate(c -> c.at.isPresent() ? DataResult.success(c)
                : DataResult.error(() -> "say where it is done: \"at\", a spot of the commission's place or \"" + Place.INSIDE + "\""));
        /** Of a goal that is done at a point, for which the whole of a place is no answer. */
        static final MapCodec<Common> AT_A_SPOT = SOMEWHERE.validate(c -> !c.at.orElseThrow().equals(Place.INSIDE) ? DataResult.success(c)
                : DataResult.error(() -> "it is done at a spot, not anywhere " + Place.INSIDE));

        /** Of a goal that is done at a merchant's. */
        static final MapCodec<Common> AT_A_MERCHANTS = CODEC.validate(c -> c.at.isEmpty() ? DataResult.success(c)
                : DataResult.error(() -> "it is done at a merchant's, not at a spot: no \"at\""));

        /** Whether the conditions hold for {@code player}'s commission, with what is done done by {@code who}. */
        boolean holds(ServerPlayer player, LivingEntity who) {
            return when.stream().allMatch(c -> When.holds(c, player, who));
        }
    }

    String type();

    Common common();

    /** How much of it there is to do. */
    default int count() {
        return 1;
    }

    /** What there is to do, without where and on what conditions. {@code spot} is what {@code at} is called. */
    Component task(ServerPlayer player, Component spot);

    /** What there is to do, in the data's own words or put together. */
    default Component describe(ServerPlayer player, Optional<Place> place) {
        if (common().text().isPresent()) return common().text().get();
        Component spot = common().at().map(at -> spotName(place, at)).orElse(Component.empty());
        MutableComponent text = Component.empty().append(task(player, spot));
        if (this instanceof Kill && common().at().isPresent()) text.append(Component.translatable("apoc_trade.when.at", spot));
        if (this instanceof Kill kill) kill.shot().forEach(part -> text.append(Component.translatable("apoc_trade.when.and", part)));
        for (Condition c : common().when()) When.describe(c).ifPresent(part -> text.append(Component.translatable("apoc_trade.when.and", part)));
        return text;
    }

    private static Component spotName(Optional<Place> place, String at) {
        if (place.isEmpty()) return Component.literal(at);
        if (at.equals(Place.INSIDE)) return place.get().name();
        Place.Spot spot = place.get().spots().get(at);
        return spot == null ? Component.literal(at) : spot.name();
    }

    /** {@code visit}: go there. {@code {"type": "visit", "at": "guard_booth"}}. */
    record Visit(Common common) implements Goal {
        static final MapCodec<Visit> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Common.SOMEWHERE.forGetter(Visit::common)).apply(i, Visit::new));

        @Override
        public String type() {
            return "visit";
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            return Component.translatable("apoc_trade.commission.task.visit", spot);
        }
    }

    /**
     * {@code inspect} and {@code mark}: work at a spot for some {@code seconds} (3 by default) without walking off, begun
     * by using what floats there. With {@code uses}, {@code count} of these items go into it as it is done.
     * {@code {"type": "mark", "at": "roof", "uses": {"item": "minecraft:redstone_torch"}}}.
     */
    record Work(String type, Common common, float seconds, Optional<Ingredient> uses, int items) implements Goal {
        private static MapCodec<Work> codec(String type) {
            return RecordCodecBuilder.mapCodec(i -> i.group(
                    Common.AT_A_SPOT.forGetter(Work::common),
                    ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("seconds", 3F).forGetter(Work::seconds),
                    Ingredient.CODEC_NONEMPTY.optionalFieldOf("uses").forGetter(Work::uses),
                    ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Work::items)
            ).apply(i, (common, seconds, uses, items) -> new Work(type, common, seconds, uses, items)));
        }

        public int ticks() {
            return Math.max(1, Math.round(seconds * 20));
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            if (uses.isPresent()) return Component.translatable("apoc_trade.commission.task." + type + ".with", spot, items, When.name(uses.get()));
            return Component.translatable("apoc_trade.commission.task." + type, spot);
        }
    }

    /**
     * {@code fetch}: take something that lies at a spot, for those on this commission alone, and hand it in. It is an item
     * like any other until then, and lies there again for one who has lost it.
     * {@code {"type": "fetch", "at": "records", "item": {"name": "Test records", "look": "minecraft:writable_book"}}}:
     * {@code look} is the item whose picture it has.
     */
    record Fetch(Common common, Component name, ResourceLocation look) implements Goal {
        private record Thing(Component name, ResourceLocation look) {
            static final Codec<Thing> CODEC = RecordCodecBuilder.create(i -> i.group(
                    ComponentSerialization.CODEC.fieldOf("name").forGetter(Thing::name),
                    ResourceLocation.CODEC.fieldOf("look").forGetter(Thing::look)
            ).apply(i, Thing::new));
        }

        static final MapCodec<Fetch> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.AT_A_SPOT.forGetter(Fetch::common),
                Thing.CODEC.fieldOf("item").forGetter(f -> new Thing(f.name, f.look))
        ).apply(i, (common, thing) -> new Fetch(common, thing.name, thing.look)));

        @Override
        public String type() {
            return "fetch";
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            return Component.translatable("apoc_trade.commission.task.fetch", spot, name);
        }
    }

    /**
     * {@code kill}: kill so many of an entity type ({@code minecraft:zombie}) or tag ({@code #minecraft:undead}). The kills
     * of the player's whole squad count, companions' too; what {@code when} says of wearing and holding, and
     * {@code distance} and {@code headshot}, is of whoever made the kill. With {@code at}, only what dies there counts.
     * {@code {"type": "kill", "entity": "apoc_mobs:bandit", "count": 5, "distance": {"min": 60}, "headshot": true}}: how far
     * off it was, in blocks, {@code min}, {@code max} or both; and whether it had to be a gun's shot to the head.
     */
    record Kill(Common common, ExtraCodecs.TagOrElementLocation entity, int count, Distance distance, boolean headshot) implements Goal {
        public record Distance(double min, double max) {
            static final Distance ANY = new Distance(0, Double.MAX_VALUE);
            static final Codec<Distance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Codec.doubleRange(0, 1024).optionalFieldOf("min", 0D).forGetter(Distance::min),
                    Codec.doubleRange(0, 1024).optionalFieldOf("max", Double.MAX_VALUE).forGetter(Distance::max)
            ).apply(i, Distance::new));
        }

        static final MapCodec<Kill> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.CODEC.forGetter(Kill::common),
                ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("entity").forGetter(Kill::entity),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Kill::count),
                Distance.CODEC.optionalFieldOf("distance", Distance.ANY).forGetter(Kill::distance),
                Codec.BOOL.optionalFieldOf("headshot", false).forGetter(Kill::headshot)
        ).apply(i, Kill::new));

        @Override
        public String type() {
            return "kill";
        }

        /** Whether {@code victim}, of the kind asked for, died as asked by {@code killer}'s hand. */
        boolean counts(LivingEntity victim, LivingEntity killer, boolean head) {
            if (!is(victim.getType(), entity) || headshot && !head) return false;
            double far = victim.distanceTo(killer);
            return far >= distance.min && far <= distance.max;
        }

        /** Whether {@code type} is {@code which}, or tagged with it. */
        public static boolean is(EntityType<?> type, ExtraCodecs.TagOrElementLocation which) {
            return which.tag() ? type.is(TagKey.create(Registries.ENTITY_TYPE, which.id())) : EntityType.getKey(type).equals(which.id());
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            Component name = entity.tag() ? Component.translatableWithFallback("tag.entity_type." + entity.id().toLanguageKey().replace('/', '.'), entity.toString())
                    : BuiltInRegistries.ENTITY_TYPE.get(entity.id()).getDescription();
            return Component.translatable("apoc_trade.commission.task.kill", count, name);
        }

        /** From how far and where the shot is to go, in words. */
        private List<Component> shot() {
            List<Component> parts = new ArrayList<>();
            if (distance.min > 0) parts.add(Component.translatable("apoc_trade.when.farther", (int) distance.min));
            if (distance.max < Double.MAX_VALUE) parts.add(Component.translatable("apoc_trade.when.nearer", (int) distance.max));
            if (headshot) parts.add(Component.translatable("apoc_trade.when.headshot"));
            return parts;
        }
    }

    /**
     * {@code deliver}: hand items in. With {@code extracted}, only what the player extracts with counts, and is taken
     * then; without apoc-raid nobody extracts, and it is handed in like any other.
     */
    record Deliver(Common common, Ingredient ingredient, int count, boolean extracted) implements Goal {
        private static final boolean RAID = ModList.get().isLoaded("apoc_raid");
        static final MapCodec<Deliver> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.AT_A_MERCHANTS.forGetter(Deliver::common),
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Deliver::ingredient),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Deliver::count),
                Codec.BOOL.optionalFieldOf("extracted", false).forGetter(Deliver::extracted)
        ).apply(i, Deliver::new));

        @Override
        public String type() {
            return "deliver";
        }

        /** Whether it is handed to the merchant, rather than taken on extraction. */
        public boolean byHand() {
            return !extracted || !RAID;
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            return Component.translatable(byHand() ? "apoc_trade.commission.task.deliver" : "apoc_trade.commission.task.bring", count, When.name(ingredient));
        }
    }

    /**
     * {@code gun}: hand in a gun made up as asked ({@link GunSpec}): the gunsmith's work. It goes with all that is on it.
     * {@code {"type": "gun", "gun": {"id": "tacz:m4a1", "attachments": {"scope": "tacz:scope_acog_ta31"}}}}.
     */
    record Gun(Common common, GunSpec gun, int count) implements Goal {
        static final MapCodec<Gun> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.AT_A_MERCHANTS.forGetter(Gun::common),
                GunSpec.CODEC.fieldOf("gun").forGetter(Gun::gun),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Gun::count)
        ).apply(i, Gun::new));

        @Override
        public String type() {
            return "gun";
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            return Component.translatable("apoc_trade.commission.task.deliver", count, gun.describe());
        }
    }

    /**
     * {@code bring_home}: bring back one of those taken on for the sortie, who was long enough on it and did her share
     * ({@link Commissions#broughtHome}, which apoc-companion calls of its reserve). {@code who}: {@code alive} (if left out),
     * {@code fallen}: her body, or {@code any}. {@code {"type": "bring_home", "who": "alive", "count": 3}}.
     */
    record BringHome(Common common, Who who, int count) implements Goal {
        public enum Who implements StringRepresentable {
            ALIVE, FALLEN, ANY;

            static final Codec<Who> CODEC = StringRepresentable.fromEnum(Who::values);

            boolean is(boolean alive) {
                return this == ANY || (this == ALIVE) == alive;
            }

            @Override
            public String getSerializedName() {
                return name().toLowerCase(Locale.ROOT);
            }
        }

        static final MapCodec<BringHome> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.AT_A_MERCHANTS.forGetter(BringHome::common),
                Who.CODEC.optionalFieldOf("who", Who.ALIVE).forGetter(BringHome::who),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(BringHome::count)
        ).apply(i, BringHome::new));

        @Override
        public String type() {
            return "bring_home";
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            return Component.translatable("apoc_trade.commission.task.bring_home." + who.getSerializedName(), count);
        }
    }

    /** {@code advancement}: have an advancement; one had before counts, so in a pool nothing else asked for is done only once. */
    record Advance(Common common, ResourceLocation advancement) implements Goal {
        static final MapCodec<Advance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Common.AT_A_MERCHANTS.forGetter(Advance::common),
                ResourceLocation.CODEC.fieldOf("advancement").forGetter(Advance::advancement)
        ).apply(i, Advance::new));

        @Override
        public String type() {
            return "advancement";
        }

        public boolean done(ServerPlayer player) {
            return new Conditions.Advancement(advancement).test(player);
        }

        @Override
        public Component task(ServerPlayer player, Component spot) {
            AdvancementHolder holder = player.server.getAdvancements().get(advancement);
            Component name = holder == null ? Component.literal(advancement.toString()) : Advancement.name(holder);
            return Component.translatable("apoc_trade.commission.task.advancement", name);
        }
    }
}
