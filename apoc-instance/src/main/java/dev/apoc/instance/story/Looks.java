package dev.apoc.instance.story;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instances;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.Belongings;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.StreamSupport;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What a {@link Story} can wait for that has to do with the instance itself: where the player is, who is left, what they carry. */
public final class Looks {
    private static final DeferredRegister<MapCodec<? extends Condition>> TYPES = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocInstance.MODID);

    static {
        TYPES.register("near", () -> Near.CODEC);
        TYPES.register("gone", () -> Gone.CODEC);
        TYPES.register("carries", () -> Carries.CODEC);
        TYPES.register("empty_handed", () -> EmptyHanded.CODEC);
        TYPES.register("switched_on", () -> SwitchedOn.CODEC);
        TYPES.register("safehouse", () -> Safehouse.CODEC);
        TYPES.register("ferry_called", () -> FerryCalled.CODEC);
    }

    private Looks() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        FerryCalled.listen();
    }

    /** {@code apoc_instance:near}: the player is within so many blocks of the marker {@code at} of the instance they are in. */
    public record Near(String at, double within) implements Condition {
        static final MapCodec<Near> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(Near::at),
                Codec.doubleRange(0.5, 512).optionalFieldOf("within", 3.0).forGetter(Near::within)
        ).apply(i, Near::new));

        @Override
        public MapCodec<Near> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Instances.around(player).flatMap(instance -> instance.place(at)).filter(pos -> player.position().closerThan(Vec3.atBottomCenterOf(pos), within)).isPresent();
        }
    }

    /** {@code apoc_instance:gone}: nobody with the scoreboard tag {@code tag} is alive in the instance the player is in. */
    public record Gone(String tag) implements Condition {
        static final MapCodec<Gone> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("tag").forGetter(Gone::tag)
        ).apply(i, Gone::new));

        @Override
        public MapCodec<Gone> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            return Instances.around(player).filter(instance -> StreamSupport.stream(level.getAllEntities().spliterator(), false)
                    .noneMatch(e -> e instanceof LivingEntity one && one.isAlive() && one.getTags().contains(tag) && instance.holds(level, one.blockPosition()))).isPresent();
        }
    }

    /** {@code apoc_instance:empty_handed}: the player has nothing on them at all, worn or carried. */
    public record EmptyHanded() implements Condition {
        static final MapCodec<EmptyHanded> CODEC = MapCodec.unit(new EmptyHanded());

        @Override
        public MapCodec<EmptyHanded> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Belongings.of(player).isEmpty() && GearQuery.get().worn(player).stream().allMatch(ItemStack::isEmpty);
        }
    }

    /** {@code apoc_instance:switched_on}: the deploy point at the marker {@code at} of the instance the player is in is on. */
    public record SwitchedOn(String at) implements Condition {
        static final MapCodec<SwitchedOn> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("at").forGetter(SwitchedOn::at)
        ).apply(i, SwitchedOn::new));

        @Override
        public MapCodec<SwitchedOn> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Instances.around(player).filter(instance -> instance.active().contains(at)).isPresent();
        }
    }

    /** {@code apoc_instance:safehouse}: the player is within reach of a safehouse whose generator runs. */
    public record Safehouse() implements Condition {
        static final MapCodec<Safehouse> CODEC = MapCodec.unit(new Safehouse());

        @Override
        public MapCodec<Safehouse> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return SafehouseQuery.get().at(player.serverLevel(), player.blockPosition()).isPresent();
        }
    }

    /** {@code apoc_instance:ferry_called}: a ferry is on its way to the instance the player is in, or there ({@link PickupEvent}). */
    public record FerryCalled() implements Condition {
        static final MapCodec<FerryCalled> CODEC = MapCodec.unit(new FerryCalled());
        /** The pads one has been called to, by their beacons. A restart forgets them, as it does the ferries. */
        private static final Set<GlobalPos> CALLED = new HashSet<>();

        @Override
        public MapCodec<FerryCalled> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            return Instances.around(player).filter(instance -> CALLED.stream().anyMatch(pad -> pad.dimension() == level.dimension() && instance.holds(level, pad.pos()))).isPresent();
        }

        static void listen() {
            NeoForge.EVENT_BUS.addListener((PickupEvent.Called event) -> CALLED.add(pad(event)));
            NeoForge.EVENT_BUS.addListener((PickupEvent.Cancelled event) -> CALLED.remove(pad(event)));
            NeoForge.EVENT_BUS.addListener((PickupEvent.Departed event) -> CALLED.remove(pad(event)));
            NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> CALLED.clear());
        }

        private static GlobalPos pad(PickupEvent event) {
            return GlobalPos.of(event.level().dimension(), event.pad().beacon());
        }
    }

    /** {@code apoc_instance:carries}: the player has {@code count} of {@code item} on them, wherever: in the inventory, the rig, the backpack. */
    public record Carries(Ingredient item, int count) implements Condition {
        static final MapCodec<Carries> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("item").forGetter(Carries::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Carries::count)
        ).apply(i, Carries::new));

        @Override
        public MapCodec<Carries> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Belongings.of(player).stream().map(Belongings.Thing::stack).filter(item).mapToInt(stack -> stack.getCount()).sum() >= count;
        }
    }
}
