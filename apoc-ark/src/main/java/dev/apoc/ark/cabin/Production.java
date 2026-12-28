package dev.apoc.ark.cabin;

import dev.apoc.ark.cabin.WorkshopPlans.Plan;
import dev.apoc.ark.cabin.WorkshopPlans.Recipe;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A machine is owned by one cabin. Each unlocked job has its own recipe, output, timer and paid charges. */
public final class Production {
    public static final int CAP = 5, FAST = 3, SLOTS = 3;
    private final boolean ammo;
    private int tier = 1;
    private final Job[] jobs = {new Job(true), new Job(false), new Job(false)};

    public Production(boolean ammo) { this.ammo = ammo; }

    public Plan plan() { return WorkshopPlans.get(ammo); }
    public boolean ammo() { return ammo; }
    public Item fuel() { return ammo ? Items.COPPER_INGOT : Items.COAL; }
    public int tier() { return tier; }
    public int slots() { return (tier + 1) / 2; }
    public Job job(int index) { return jobs[index]; }

    public static int held(Inventory inventory, ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) return 0;
        int count = 0;
        for (var stack : inventory.items) if (stack.is(item)) count += stack.getCount();
        return count;
    }

    /** Check the whole bill first. The server thread is the only writer. */
    boolean upgrade(Inventory inventory) {
        Map<ResourceLocation, Integer> cost = plan().cost(tier);
        if (cost.isEmpty()) return false;
        for (var entry : cost.entrySet())
            if (held(inventory, entry.getKey()) < entry.getValue()) return false;
        for (var entry : cost.entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(entry.getKey());
            int remaining = entry.getValue();
            for (int i = 0; i < inventory.items.size() && remaining > 0; i++) {
                if (inventory.getItem(i).is(item)) remaining -= inventory.removeItem(i, remaining).getCount();
            }
        }
        inventory.setChanged();
        tier++;
        return true;
    }

    /** A bit per active job, plus one bit for accelerated operation. */
    int motion(ServerPlayer owner) {
        int flags = 0;
        for (int i = 0; i < slots(); i++) if (jobs[i].running(owner)) {
            flags |= 1 << i;
            if (jobs[i].charges > 0) flags |= 8;
        }
        return flags;
    }

    boolean hasStock() {
        for (Job job : jobs) if (job.stock > 0) return true;
        return false;
    }

    boolean full() {
        boolean assigned = false;
        for (int i = 0; i < slots(); i++) {
            var job = jobs[i];
            if (job.id() == null) continue;
            if (job.limit() == 0 || job.stock < job.limit()) return false;
            assigned = true;
        }
        return assigned;
    }

    public final class Job {
        private ResourceLocation selected;
        private final boolean primary;
        private int stock, progress, duration, charges, target = CAP;
        private boolean paused;

        private Job(boolean primary) { this.primary = primary; }

        public ResourceLocation id() {
            if (selected == null && primary) {
                for (var p : plan().products()) if (p.allowed(ammo, 1, null)) {
                    selected = p.id();
                    break;
                }
            }
            return selected;
        }

        public Recipe product() { return plan().find(id()); }
        public int stock() { return stock; }
        public int charges() { return charges; }
        public int target() { return target; }
        public boolean paused() { return paused; }
        public void pause() { paused = !paused; }
        public void cycleTarget() { target = target % CAP + 1; }

        public int limit() {
            Recipe p = product();
            if (p == null || tier < p.level()) return 0;
            int batches = Mth.positiveCeilDiv(p.capacity(tier) * target, CAP * p.batch());
            return Math.min(p.capacity(tier), batches * p.batch());
        }

        public int progress() {
            Recipe p = product();
            if (p == null || tier < p.level() || duration == 0 || duration == p.seconds(tier)) return progress;
            return (int)((long)progress * p.seconds(tier) / duration);
        }

        public boolean running(ServerPlayer owner) {
            Recipe p = product();
            return !paused && p != null && stock < limit() && p.allowed(ammo, tier, owner);
        }

        /** One online second. Retiming preserves the fraction completed across upgrades and reloads. */
        public boolean advance(ServerPlayer owner) {
            if (!running(owner)) return false;
            Recipe p = product();
            progress = progress() + (charges > 0 ? FAST : 1);
            duration = p.seconds(tier);
            if (progress >= duration) {
                progress = 0;
                stock = Math.min(stock + p.batch(), limit());
                if (charges > 0) charges--;
            }
            return true;
        }

        public boolean select(ResourceLocation id, ServerPlayer player) {
            Recipe p = plan().find(id);
            if (stock > 0 || p == null || id.equals(id()) || !p.allowed(ammo, tier, player)) return false;
            selected = id;
            progress = duration = 0;
            return true;
        }

        public boolean feed(Inventory inv) {
            if (charges >= CAP || product() == null) return false;
            for (int i = 0; i < inv.items.size(); i++) {
                if (inv.getItem(i).is(fuel())) {
                    inv.removeItem(i, 1);
                    inv.setChanged();
                    charges++;
                    return true;
                }
            }
            return false;
        }

        /** A removed recipe stops producing. Its existing output can still be collected by original id. */
        public boolean collect(Inventory inv) {
            if (stock == 0 || selected == null || !WorkshopPlans.available(ammo, selected)) return false;
            ItemStack sample = WorkshopPlans.sample(ammo, selected);
            if (sample.isEmpty()) return false;
            int before = stock;
            for (boolean empty : new boolean[]{false, true}) {
                for (int i = 0; i < inv.items.size() && stock > 0; i++) {
                    ItemStack dest = inv.getItem(i);
                    if (empty != dest.isEmpty() || !empty && !ItemStack.isSameItemSameComponents(dest, sample)) continue;
                    int n = Math.min(stock, inv.getMaxStackSize(sample) - dest.getCount());
                    if (n <= 0) continue;
                    if (empty) inv.setItem(i, sample.copyWithCount(n));
                    else dest.grow(n);
                    stock -= n;
                }
            }
            if (before != stock) inv.setChanged();
            return before != stock;
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (selected != null) tag.putString("product", selected.toString());
            tag.putInt("stock", stock);
            tag.putInt("progress", progress);
            tag.putInt("duration", duration);
            tag.putInt("charges", charges);
            tag.putInt("target", target);
            tag.putBoolean("paused", paused);
            return tag;
        }

        private void load(CompoundTag tag) {
            if (!tag.contains("product")) return;
            selected = ResourceLocation.tryParse(tag.getString("product"));
            if (selected == null) return;
            stock = Mth.clamp(tag.getInt("stock"), 0, 30000);
            duration = Mth.clamp(tag.getInt("duration"), 0, 30000);
            progress = Mth.clamp(tag.getInt("progress"), 0, duration == 0 ? 29999 : duration - 1);
            charges = Mth.clamp(tag.getInt("charges"), 0, CAP);
            target = Mth.clamp(tag.getInt("target"), 1, CAP);
            paused = tag.getBoolean("paused");
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("tier", tier);
        ListTag list = new ListTag();
        for (Job job : jobs) list.add(job.save());
        tag.put("jobs", list);
        return tag;
    }

    public void load(CompoundTag tag) {
        tier = Mth.clamp(tag.getInt("tier"), 1, WorkshopPlans.LEVELS);
        if (!tag.contains("jobs")) jobs[0].load(tag);
        else {
            ListTag list = tag.getList("jobs", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(list.size(), SLOTS); i++) jobs[i].load(list.getCompound(i));
        }
    }
}
