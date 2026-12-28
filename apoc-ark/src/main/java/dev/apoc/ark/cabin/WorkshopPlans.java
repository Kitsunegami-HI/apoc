package dev.apoc.ark.cabin;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.compat.tacz.WorkshopGuns;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** The server owns both catalogs. A menu holds a snapshot and expires on reload. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class WorkshopPlans {
    public static final int LEVELS = 5, MAX_PRODUCTS = 48;
    private static final Codec<List<Integer>> CURVE = Codec.intRange(0, 30000).listOf(LEVELS, LEVELS);

    public record Recipe(ResourceLocation id, String label, int level, int batch, List<Integer> seconds,
                         List<Integer> capacity, Optional<ResourceLocation> blueprint) {
        private static final Codec<Recipe> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(Recipe::id),
                Codec.string(0, 60).optionalFieldOf("label", "").forGetter(Recipe::label),
                Codec.intRange(1, LEVELS).fieldOf("level").forGetter(Recipe::level),
                Codec.intRange(1, 512).fieldOf("batch").forGetter(Recipe::batch),
                CURVE.fieldOf("seconds").forGetter(Recipe::seconds),
                CURVE.fieldOf("capacity").forGetter(Recipe::capacity),
                ResourceLocation.CODEC.optionalFieldOf("blueprint").forGetter(Recipe::blueprint)
        ).apply(i, Recipe::new));

        public int seconds(int tier) { return seconds.get(tier - 1); }
        public int capacity(int tier) { return capacity.get(tier - 1); }

        public boolean learned(ServerPlayer player) {
            return blueprint.isEmpty() || player != null && gates.getOrDefault(blueprint.get(), Optional.empty())
                    .filter(condition -> condition.test(player)).isPresent();
        }

        public boolean allowed(boolean ammo, int tier, ServerPlayer owner) {
            return tier >= level && available(ammo, id) && learned(owner);
        }
    }

    public record Plan(List<Map<ResourceLocation, Integer>> upgrades, List<Recipe> products) {
        private static final Codec<Map<ResourceLocation, Integer>> COST =
                Codec.unboundedMap(ResourceLocation.CODEC, Codec.intRange(1, 2304));
        public static final Codec<Plan> CODEC = RecordCodecBuilder.<Plan>create(i -> i.group(
                COST.listOf(LEVELS - 1, LEVELS - 1).fieldOf("upgrades").forGetter(Plan::upgrades),
                Recipe.CODEC.listOf(1, MAX_PRODUCTS).fieldOf("products").forGetter(Plan::products)
        ).apply(i, Plan::new)).validate(Plan::validate);

        private DataResult<Plan> validate() {
            for (var cost : upgrades) if (cost.isEmpty() || cost.size() > 6)
                return DataResult.error(() -> "Each upgrade needs 1 to 6 materials");
            var ids = new HashSet<ResourceLocation>();
            for (var p : products) {
                if (!ids.add(p.id())) return DataResult.error(() -> "Duplicate workshop product " + p.id());
                for (int tier = p.level; tier <= LEVELS; tier++) {
                    if (p.seconds(tier) == 0 || p.capacity(tier) < p.batch)
                        return DataResult.error(() -> "Missing time or insufficient capacity for " + p.id());
                }
            }
            return DataResult.success(this);
        }

        public Recipe find(ResourceLocation id) {
            for (Recipe p : products) if (p.id().equals(id)) return p;
            return null;
        }

        public Map<ResourceLocation, Integer> cost(int tier) {
            return tier >= LEVELS || upgrades.isEmpty() ? Map.of() : upgrades.get(tier - 1);
        }
    }

    private static final ResourceLocation AMMO = ApocArk.id("ammunition");
    private static final ResourceLocation SUPPLY = ApocArk.id("supplies");
    private static final Plan EMPTY = new Plan(List.of(), List.of());
    private static Map<ResourceLocation, Optional<Condition>> gates = Map.of();
    private static final CodecJsonLoader<Plan> LOADER = new CodecJsonLoader<>("apoc_ark/workshop", Plan.CODEC) {
        @Override protected void onLoaded(Map<ResourceLocation, Plan> entries) {
            var compiled = new HashMap<ResourceLocation, Optional<Condition>>();
            for (var plan : entries.values()) for (Recipe p : plan.products())
                p.blueprint().ifPresent(id -> compiled.computeIfAbsent(id, WorkshopPlans::gate));
            gates = Map.copyOf(compiled);
        }
    };

    private WorkshopPlans() {}

    @SubscribeEvent static void register(AddReloadListenerEvent event) { event.addListener(LOADER); }

    public static Plan get(boolean ammo) {
        return LOADER.entries().getOrDefault(ammo ? AMMO : SUPPLY, EMPTY);
    }

    private static Optional<Condition> gate(ResourceLocation id) {
        if (!ModList.get().isLoaded("apoc_trade")) return Optional.empty();
        JsonObject spec = new JsonObject();
        spec.addProperty("type", "apoc_trade:unlocked");
        spec.addProperty("unlock", id.toString());
        return Condition.CODEC.parse(JsonOps.INSTANCE, spec).result();
    }

    public static boolean available(boolean ammo, ResourceLocation id) {
        if (ammo && id.getNamespace().equals("tacz"))
            return ModList.get().isLoaded("tacz") && WorkshopGuns.available(id);
        return BuiltInRegistries.ITEM.get(id) != Items.AIR;
    }

    public static ItemStack sample(boolean ammo, ResourceLocation id) {
        if (ammo && id.getNamespace().equals("tacz"))
            return ModList.get().isLoaded("tacz") ? WorkshopGuns.rounds(id, 1) : ItemStack.EMPTY;
        return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }
}
