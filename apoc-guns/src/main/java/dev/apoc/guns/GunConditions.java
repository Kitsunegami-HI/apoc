package dev.apoc.guns;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tacz.guns.api.item.IGun;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.service.Belongings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What data that goes by the lib's {@link Condition}s (a story of apoc-instance's, a commission) can ask of the guns and
 * magazines a player has on them, wherever: in the hands, the inventory, the rig, the backpack.
 */
final class GunConditions {
    private static final DeferredRegister<MapCodec<? extends Condition>> TYPES = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocGuns.MODID);

    static {
        TYPES.register("gun", () -> Gun.CODEC);
        TYPES.register("magazine", () -> Filled.CODEC);
    }

    private GunConditions() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** {@code apoc_guns:gun}: the player has a gun of TaCZ's with at least {@code rounds} in it, the one in its chamber counted; with 0, any gun. */
    record Gun(int rounds) implements Condition {
        static final MapCodec<Gun> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(0, 10000).optionalFieldOf("rounds", 0).forGetter(Gun::rounds)
        ).apply(i, Gun::new));

        @Override
        public MapCodec<Gun> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Belongings.of(player).stream().map(Belongings.Thing::stack).anyMatch(this::test);
        }

        private boolean test(ItemStack stack) {
            return IGun.getIGunOrNull(stack) != null && Loads.inMagazine(stack) + Loads.inChamber(stack) >= rounds;
        }
    }

    /** {@code apoc_guns:magazine}: the player has a magazine, not in a gun, with at least {@code rounds} in it. */
    record Filled(int rounds) implements Condition {
        static final MapCodec<Filled> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(0, 10000).optionalFieldOf("rounds", 1).forGetter(Filled::rounds)
        ).apply(i, Filled::new));

        @Override
        public MapCodec<Filled> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Belongings.of(player).stream().map(Belongings.Thing::stack).anyMatch(stack -> MagazineItem.which(stack) != null && MagazineItem.in(stack).size() >= rounds);
        }
    }
}
