package dev.apoc.raid.compat.guns;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.raid.compat.tacz.TaczLoot;
import dev.apoc.raid.loot.GunLoot;
import dev.apoc.raid.loot.LootPool;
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
    /** On a gun that takes magazines, once it has been in somebody's hands: the size of the one in it. */
    private static final ResourceLocation INSERTED = ResourceLocation.fromNamespaceAndPath("apoc_guns", "inserted");
    /** On special ammunition: of which kind it is. */
    private static final ResourceLocation ROUND = ResourceLocation.fromNamespaceAndPath("apoc_guns", "round");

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

    /**
     * The standard one of the magazines among the loot, all of which are there, that is of the gun's calibre and kind. A gun
     * that has been held says itself that it takes them; of another it is guessed. Needs Timeless and Classics Zero, as
     * apoc-guns does.
     */
    @Override
    public ItemStack magazine(ItemStack gun, ItemStack round) {
        TaczLoot.Fed fed = TaczLoot.magazineFed(gun).orElse(null);
        DataComponentType<?> inserted = BuiltInRegistries.DATA_COMPONENT_TYPE.get(INSERTED), which = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MAGAZINE);
        if (fed == null || which == null || !(fed.magazine() || inserted != null && gun.has(inserted))) return ItemStack.EMPTY;
        for (LootPool pool : LootPool.LOADER.entries().values()) {
            for (LootPool.Entry entry : pool.items()) if (isFor(entry.item(), which, fed)) return filled(entry.item(), round);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public int holds(ItemStack magazine) {
        return rounds(magazine);
    }

    private static <T> boolean isFor(ItemStack stack, DataComponentType<T> which, TaczLoot.Fed fed) {
        T magazine = stack.get(which);
        if (magazine == null) return false;
        JsonObject is = which.codecOrThrow().encodeStart(JsonOps.INSTANCE, magazine).getOrThrow().getAsJsonObject();
        return is.get("ammo").getAsString().equals(fed.ammo().toString()) && is.get("kind").getAsString().equals(fed.kind())
                && (!is.has("size") || is.get("size").getAsString().equals("standard"));
    }

    /** {@code magazine}, a full one, with as many of {@code ammo} in it instead, special or not. */
    private static ItemStack filled(ItemStack magazine, ItemStack ammo) {
        ItemStack stack = magazine.copy();
        DataComponentType<?> loaded = BuiltInRegistries.DATA_COMPONENT_TYPE.get(LOADED), round = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ROUND);
        if (loaded == null || round == null || !ammo.has(round)) return stack;
        JsonObject run = new JsonObject();
        run.add("round", json(ammo, round));
        run.addProperty("count", rounds(magazine));
        JsonArray runs = new JsonArray();
        runs.add(run);
        set(stack, loaded, runs);
        return stack;
    }

    private static <T> JsonElement json(ItemStack stack, DataComponentType<T> type) {
        return type.codecOrThrow().encodeStart(JsonOps.INSTANCE, stack.get(type)).getOrThrow();
    }

    private static <T> void set(ItemStack stack, DataComponentType<T> type, JsonElement to) {
        stack.set(type, type.codecOrThrow().parse(JsonOps.INSTANCE, to).getOrThrow());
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
