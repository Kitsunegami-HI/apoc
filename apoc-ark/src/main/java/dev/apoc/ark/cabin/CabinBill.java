package dev.apoc.ark.cabin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.fml.ModList;

/** A single server-thread quote. Reserve exact ingredients before matching the flexible purple line. */
public final class CabinBill {
    public record Need(String item, int count) {
        public Component label() {
            return item.equals("purple") ? Component.translatable("apoc_ark.cabin.purple")
                    : Component.translatable(ResourceLocation.parse(item).toLanguageKey("item"));
        }

        boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;
            if (item.equals("purple")) return purple(stack);
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item);
        }
    }

    private static Need raid(String id, int count) {
        return new Need("apoc_raid:" + id, count);
    }

    public static List<Need> materials(CabinTier to) {
        return switch (to) {
            case T1, T2 -> List.of();
            case T3 -> List.of(raid("nail_box", 4), raid("scrap_wiring", 4), raid("silicone_tube", 2), raid("copper_coil", 2));
            case T4 -> List.of(raid("brass_valve", 5), raid("server_psu", 5), raid("bearing_set", 3), raid("circuit_board", 3));
            case T5 -> List.of(raid("brushless_motor", 5), raid("servo_motor", 5), raid("etched_conduit", 4), new Need("purple", 4));
        };
    }

    private final Inventory inventory;
    private final int[] take;
    private final List<Integer> held = new ArrayList<>();
    private boolean enough = true;
    private int purpleCount;

    public static boolean purple(ItemStack stack) {
        return !stack.isEmpty() && stack.get(DataComponents.RARITY) == Rarity.EPIC;
    }

    /** Pin each choice to the displayed slot and item. Slots can repeat for stackable goods. */
    public static String choice(int slot, ItemStack stack) {
        return slot + ":" + Item.getId(stack.getItem());
    }

    public boolean select(String choices) {
        if (purpleCount == 0) return choices.isEmpty();
        String[] entries = choices.split(",", -1);
        if (entries.length != purpleCount) return false;
        int[] selected = take.clone();
        for (String entry : entries) {
            int slot = -1;
            for (int i = 0; i < take.length; i++) {
                ItemStack stack = inventory.items.get(i);
                if (purple(stack) && entry.equals(choice(i, stack)) && stack.getCount() > selected[i]) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return false;
            selected[slot]++;
        }
        System.arraycopy(selected, 0, take, 0, take.length);
        purpleCount = 0;
        return true;
    }

    /** No raid loot exists in the standalone ark. A missing individual item in a modpack still blocks the upgrade. */
    public static CabinBill quote(ServerPlayer player, CabinTier to) {
        return new CabinBill(player.getInventory(), ModList.get().isLoaded("apoc_raid") ? materials(to) : List.of());
    }

    public CabinBill(Inventory inventory, List<Need> needs) {
        this.inventory = inventory;
        take = new int[inventory.items.size()];
        for (Need need : needs) {
            boolean flexible = need.item().equals("purple");
            if (flexible) purpleCount = need.count();
            int found = 0;
            for (int i = 0; i < take.length; i++) {
                ItemStack stack = inventory.items.get(i);
                if (!need.accepts(stack)) continue;
                int available = stack.getCount() - take[i];
                if (!flexible) take[i] += Math.min(available, Math.max(0, need.count() - found));
                found += available;
            }
            held.add(found);
            enough &= found >= need.count();
        }
    }

    public List<Integer> held() {
        return List.copyOf(held);
    }

    public boolean enough() {
        return enough;
    }

    /** Called once, after a successful debit. No calls to container menus or off-hand slots. */
    public void consume() {
        if (!enough || purpleCount > 0) throw new IllegalStateException("Incomplete cabin bill");
        for (int i = 0; i < take.length; i++) {
            if (take[i] > 0) inventory.removeItem(i, take[i]);
        }
        inventory.setChanged();
        enough = false;
    }
}
