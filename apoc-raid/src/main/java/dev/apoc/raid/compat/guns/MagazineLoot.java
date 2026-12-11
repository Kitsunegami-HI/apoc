package dev.apoc.raid.compat.guns;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.raid.loot.GunLoot;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * apoc-guns' magazines among the loot: full in the data, and found with some of that in them. Known by the ids of the item
 * and its component, which read {@code [{"count": 30}]}.
 */
public final class MagazineLoot implements GunLoot {
    public static final ResourceLocation MAGAZINE = ResourceLocation.fromNamespaceAndPath("apoc_guns", "magazine");
    public static final ResourceLocation LOADED = ResourceLocation.fromNamespaceAndPath("apoc_guns", "loaded");

    @Override
    public boolean known(ItemStack stack) {
        return true;
    }

    /** One in four is empty; the others have anything from a single round to all of them. */
    @Override
    public void found(ItemStack stack, RandomSource random) {
        DataComponentType<?> loaded = BuiltInRegistries.DATA_COMPONENT_TYPE.get(LOADED);
        if (loaded != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(MAGAZINE)) load(stack, loaded, random);
    }

    private static <T> void load(ItemStack magazine, DataComponentType<T> loaded, RandomSource random) {
        T full = magazine.get(loaded);
        if (full == null) return;
        JsonArray runs = loaded.codecOrThrow().encodeStart(JsonOps.INSTANCE, full).getOrThrow().getAsJsonArray();
        int rounds = count(runs);
        if (rounds == 0) return;
        int left = random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(rounds);
        JsonArray some = new JsonArray();
        for (JsonElement run : runs) {
            JsonObject of = run.getAsJsonObject();
            int n = Math.min(left, of.get("count").getAsInt());
            if (n == 0) break;
            of.addProperty("count", n);
            some.add(of);
            left -= n;
        }
        if (some.isEmpty()) magazine.remove(loaded);
        else magazine.set(loaded, loaded.codecOrThrow().parse(JsonOps.INSTANCE, some).getOrThrow());
    }

    /** How many rounds are in {@code magazine}. */
    public static int rounds(ItemStack magazine) {
        DataComponentType<?> loaded = BuiltInRegistries.DATA_COMPONENT_TYPE.get(LOADED);
        return loaded == null ? 0 : rounds(magazine, loaded);
    }

    private static <T> int rounds(ItemStack magazine, DataComponentType<T> loaded) {
        T rounds = magazine.get(loaded);
        return rounds == null ? 0 : count(loaded.codecOrThrow().encodeStart(JsonOps.INSTANCE, rounds).getOrThrow().getAsJsonArray());
    }

    private static int count(JsonArray runs) {
        int count = 0;
        for (JsonElement run : runs) count += run.getAsJsonObject().get("count").getAsInt();
        return count;
    }
}
