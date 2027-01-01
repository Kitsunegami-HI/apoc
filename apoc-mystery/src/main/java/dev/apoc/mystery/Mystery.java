package dev.apoc.mystery;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Mystery.ID)
public final class Mystery {
    public static final String ID = "apoc_mystery";
    static final ResourceLocation VILLAGE = id("yongan");
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    public static final Supplier<EntityType<Actor>> ACTOR = ENTITIES.register("actor",
            () -> EntityType.Builder.<Actor>of(Actor::new, MobCategory.MISC).sized(.68f, 1.92f)
                    .clientTrackingRange(7).build("actor"));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    public Mystery(IEventBus bus) {
        ENTITIES.register(bus);
        ShopBoard.register(bus);
        Guide.register(bus);
        if (ModList.get().isLoaded("apoc_facility")) bus.addListener(Mystery::town);
        DeferredRegister<MapCodec<? extends Condition>> types = DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ID);
        types.register("curtain", () -> Curtain.CODEC);
        types.register(bus);
    }

    private static void town(AddPackFindersEvent event) {
        event.addPackFinders(id("packs/riverfront"), PackType.SERVER_DATA,
                Component.translatable("apoc_mystery.yongan"), PackSource.BUILT_IN, true, Pack.Position.TOP);
    }

    public record Curtain() implements Condition {
        static final MapCodec<Curtain> CODEC = MapCodec.unit(new Curtain());

        @Override
        public MapCodec<Curtain> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return Night.over(player);
        }
    }
}
