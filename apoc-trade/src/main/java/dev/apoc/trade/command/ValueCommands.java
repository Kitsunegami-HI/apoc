package dev.apoc.trade.command;

import com.google.gson.JsonElement;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.value.ValueTable;
import dev.apoc.trade.value.Values;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

/**
 * What things are worth, for {@code /apoc_trade}.
 *
 * <ul>
 *   <li>{@code value}: what the operator holds.</li>
 *   <li>{@code value list}: everything, into {@code apoc_trade-values.csv} in the game's or server's folder.</li>
 * </ul>
 */
public final class ValueCommands {
    private static final String FILE = "apoc_trade-values.csv";

    private ValueCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> value() {
        return Commands.literal("value")
                .executes(c -> held(c.getSource()))
                .then(Commands.literal("list").executes(c -> list(c.getSource())));
    }

    private static int held(CommandSourceStack source) throws CommandSyntaxException {
        ItemStack stack = source.getPlayerOrException().getMainHandItem();
        Values.Price price = Values.price(stack);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.value.held", GunMods.name(stack), stack.getCount(),
                Values.text(ItemValues.of(stack)), price == null ? "0" : Values.text(price.value()), source(price)), false);
        return (int) ItemValues.of(stack);
    }

    private static int list(CommandSourceStack source) {
        List<String> rows = rows(source.getServer());
        Path file = source.getServer().getServerDirectory().resolve(FILE).toAbsolutePath().normalize();
        try {
            // Told by its mark that it is UTF-8, as spreadsheets want.
            Files.writeString(file, "\uFEFF" + String.join("\n", rows) + "\n");
        } catch (IOException e) {
            source.sendFailure(Component.literal(file + ": " + e));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.value.listed", rows.size() - 1, file.toString()), false);
        return rows.size() - 1;
    }

    /** The whole table, as lines of a CSV file: every item, and what shares its item with others. */
    public static List<String> rows(MinecraftServer server) {
        DynamicOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        List<String> out = new ArrayList<>();
        out.add(row("ID", "Name", "Value", "Source", "Recipe"));
        for (Map.Entry<ResourceLocation, Item> e : BuiltInRegistries.ITEM.entrySet().stream()
                .map(e -> Map.entry(e.getKey().location(), e.getValue())).sorted(Map.Entry.comparingByKey()).toList()) {
            Item item = e.getValue();
            if (item == Items.AIR) continue;
            String id = e.getKey().toString();
            ItemStack stack = new ItemStack(item);
            out.add(row(id, stack.getHoverName(), Values.price(stack)));
            ValueTable.LOADER.entries().values().stream().flatMap(t -> t.special().stream()).filter(s -> s.item().items().orElseThrow().contains(stack.getItemHolder()))
                    .forEach(s -> out.add(row(id + " " + ItemPredicate.CODEC.encodeStart(ops, s.item()).getOrThrow(), stack.getHoverName(), Values.Price.set(s.value()))));
            for (Values.Variant v : Values.variants().getOrDefault(item, List.of())) out.add(row(id + " " + v.data(), GunMods.name(v.example()), v.price()));
            if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION || item == Items.TIPPED_ARROW) {
                Values.potions().stream().sorted(Comparator.comparing(Holder::getRegisteredName)).forEach(p -> {
                    ItemStack potion = PotionContents.createItemStack(item, p);
                    out.add(row(id + " " + p.getRegisteredName(), potion.getHoverName(), Values.price(potion)));
                });
            }
        }
        return out;
    }

    private static Component source(@Nullable Values.Price price) {
        return Component.translatable(price == null ? "apoc_trade.value.none" : price.worked() ? "apoc_trade.value.worked" : "apoc_trade.value.set");
    }

    private static String row(String id, Component name, @Nullable Values.Price price) {
        return row(id, name.getString(), price == null ? "" : Values.text(price.value()), source(price).getString(), price == null ? "" : price.how());
    }

    private static String row(String... cells) {
        return Arrays.stream(cells).map(c -> c.matches("[^\",\n]*") ? c : "\"" + c.replace("\"", "\"\"") + "\"").collect(Collectors.joining(","));
    }
}
