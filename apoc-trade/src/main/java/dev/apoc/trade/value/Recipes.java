package dev.apoc.trade.value;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import org.slf4j.Logger;

/** The recipes there are, whatever mod's and for whatever machine, as what goes in and what comes out. */
public final class Recipes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final FileToIdConverter FILES = FileToIdConverter.json("recipe");
    /** Where a data pack may say what goes into a recipe, of a kind that does not let it be asked (smithing, another mod's bench). */
    private static final List<String> SEVERAL = List.of("ingredients", "materials", "inputs"), ONE = List.of("ingredient", "input", "template", "base", "addition");

    /**
     * @param result what it makes, and how many
     * @param ticks  how long it takes, if it is cooked
     * @param grid   whether it is made in a crafting grid, which gives bottles and buckets back
     */
    public record Making(ResourceLocation id, ItemStack result, List<SizedIngredient> inputs, int ticks, boolean grid) {}

    private Recipes() {}

    /** All whose makings are known. */
    public static List<Making> all(MinecraftServer server) {
        List<Making> out = new ArrayList<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            try {
                making(server, holder).ifPresent(out::add);
            } catch (IOException | RuntimeException odd) {
                LOG.debug("Recipe {} cannot be made out", holder.id(), odd);
            }
        }
        return out;
    }

    private static Optional<Making> making(MinecraftServer server, RecipeHolder<?> holder) throws IOException {
        Recipe<?> recipe = holder.value();
        // What it says it makes is armour to show the trim on.
        if (recipe instanceof SmithingTrimRecipe) return Optional.empty();
        ItemStack result = recipe.getResultItem(server.registryAccess());
        if (result.isEmpty()) return Optional.empty();
        List<SizedIngredient> inputs = new ArrayList<>();
        for (Ingredient i : recipe.getIngredients()) if (!i.isEmpty()) inputs.add(new SizedIngredient(i, 1));
        if (inputs.isEmpty()) inputs = written(server, holder.id());
        if (inputs.isEmpty()) return Optional.empty();
        int ticks = recipe instanceof AbstractCookingRecipe cooking ? cooking.getCookingTime() : 0;
        return Optional.of(new Making(holder.id(), result, inputs, ticks, recipe.getType() == RecipeType.CRAFTING));
    }

    /** What goes into the recipe {@code id}, by its file. */
    private static List<SizedIngredient> written(MinecraftServer server, ResourceLocation id) throws IOException {
        List<SizedIngredient> out = new ArrayList<>();
        Optional<Resource> file = server.getResourceManager().getResource(FILES.idToFile(id));
        if (file.isEmpty()) return out;
        JsonObject json;
        try (Reader reader = file.get().openAsReader()) {
            json = JsonParser.parseReader(reader).getAsJsonObject();
        }
        DynamicOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        for (String key : SEVERAL) {
            if (json.get(key) instanceof JsonArray all) for (JsonElement one : all) out.add(input(ops, one));
        }
        // A list here is what will do instead of one another.
        for (String key : ONE) if (json.has(key)) out.add(input(ops, json.get(key)));
        return out;
    }

    /** An ingredient, maybe wrapped up with its count. */
    private static SizedIngredient input(DynamicOps<JsonElement> ops, JsonElement json) {
        JsonElement what = json;
        int count = 1;
        if (json instanceof JsonObject o) {
            if (o.has("count")) count = o.get("count").getAsInt();
            // One that is not wrapped up has the id of an item or a tag there.
            for (String in : List.of("item", "ingredient")) if (o.has(in) && !o.get(in).isJsonPrimitive()) what = o.get(in);
        }
        return new SizedIngredient(Ingredient.CODEC.parse(ops, what).getOrThrow(), count);
    }
}
