package dev.apoc.raid.supply;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SupplyPod.Kind;
import dev.apoc.raid.compat.guns.MagazineLoot;
import dev.apoc.raid.loot.LootByValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Remaining allowances, never a second inventory. Packed stacks can mix several people's identical rounds. */
final class PodManifest {
    final Map<UUID, UUID> owners = new HashMap<>();
    final List<Lot> lots = new ArrayList<>();

    static final class Lot {
        final Kind kind;
        final @Nullable UUID intended;
        final ItemStack sample;
        final ItemStack round;
        int remaining;

        Lot(Kind kind, @Nullable UUID intended, ItemStack sample, ItemStack round, int amount) {
            this.kind = kind;
            this.intended = intended;
            this.sample = sample.copyWithCount(1);
            this.round = round.copy();
            remaining = amount;
        }

        boolean suits(UUID recipient, List<ItemStack> guns) {
            if (intended != null && !recipient.equals(intended)) return false;
            if (kind != Kind.AMMO) return true;
            for (ItemStack gun : guns) {
                if (!ItemStack.isSameItemSameComponents(round, SupplyAmmo.round(gun))) continue;
                if (LootByValue.holds(sample) == 0) return true;
                ItemStack magazine = LootByValue.magazine(gun, round);
                if (magazine.isEmpty() || !magazine.is(sample.getItem())) continue;
                // apoc-guns uses one item for different magazine families. Ignore the loaded round variant.
                var which = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MagazineLoot.MAGAZINE);
                if (which == null || java.util.Objects.equals(magazine.get(which), sample.get(which))) return true;
            }
            return false;
        }
    }

    void recipients(List<? extends LivingEntity> squad) {
        for (var member : squad) if (member instanceof ServerPlayer player) {
            owners.put(player.getUUID(), player.getUUID());
            for (UUID id : CompanionQuery.get().onDutyOf(player.getUUID())) {
                if (squad.stream().anyMatch(who -> id.equals(who.getUUID()))) owners.put(id, player.getUUID());
            }
        }
    }

    /** Keep the full pool until the first assignment. Combine identical supplies across all recipients. */
    void add(Kind kind, ItemStack sample, ItemStack round, int count) {
        if (count <= 0 || sample.isEmpty()) return;
        for (var lot : lots) {
            if (lot.kind == kind && ItemStack.isSameItemSameComponents(lot.sample, sample)
                    && ItemStack.isSameItemSameComponents(lot.round, round)) {
                lot.remaining += count;
                return;
            }
        }
        lots.add(new Lot(kind, null, sample, round, count));
    }

    void resetAmmo() {
        lots.removeIf(lot -> lot.kind == Kind.AMMO);
    }

    void ammo(ItemStack gun, List<ItemStack> bought) {
        var round = SupplyAmmo.round(gun);
        for (ItemStack stack : bought) add(Kind.AMMO, stack, round, stack.getCount());
    }

    CompoundTag save(HolderLookup.Provider lookup) {
        CompoundTag tag = new CompoundTag();
        ListTag members = new ListTag();
        owners.forEach((id, player) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("companion", id);
            entry.putUUID("owner", player);
            members.add(entry);
        });
        tag.put("members", members);
        ListTag list = new ListTag();
        for (Lot lot : lots) {
            if (lot.remaining <= 0) continue;
            CompoundTag entry = new CompoundTag();
            entry.putString("kind", lot.kind.name());
            entry.putInt("remaining", lot.remaining);
            if (lot.intended != null) entry.putUUID("for", lot.intended);
            entry.put("sample", lot.sample.save(lookup));
            if (!lot.round.isEmpty()) entry.put("round", lot.round.save(lookup));
            list.add(entry);
        }
        tag.put("lots", list);
        return tag;
    }

    void load(CompoundTag tag, HolderLookup.Provider lookup) {
        for (Tag data : tag.getList("members", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) data;
            if (entry.hasUUID("companion") && entry.hasUUID("owner")) owners.put(entry.getUUID("companion"), entry.getUUID("owner"));
        }
        for (Tag data : tag.getList("lots", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) data;
            int count = entry.getInt("remaining");
            Kind kind;
            try {
                kind = Kind.valueOf(entry.getString("kind"));
            } catch (IllegalArgumentException unknown) {
                continue;
            }
            UUID id = entry.hasUUID("for") ? entry.getUUID("for") : null;
            if (count < 1 || id != null && !owners.containsKey(id)) continue;
            ItemStack round = ItemStack.parseOptional(lookup, entry.getCompound("round"));
            var sample = ItemStack.parseOptional(lookup, entry.getCompound("sample"));
            if (sample.isEmpty() || kind == Kind.AMMO && round.isEmpty()) continue;
            lots.add(new Lot(kind, id, sample, round, count));
        }
    }
}
