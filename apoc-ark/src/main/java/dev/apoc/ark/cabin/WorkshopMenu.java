package dev.apoc.ark.cabin;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.cabin.WorkshopUnit.Station;
import dev.apoc.lib.service.GunWear;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;

public final class WorkshopMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocArk.MODID);
    public static final Supplier<MenuType<WorkshopMenu>> TYPE = MENUS.register("workshop",
            () -> IMenuTypeExtension.create((id, inv, buf) -> new WorkshopMenu(id, inv, null, null, null, Sheet.read(buf))));
    public static final int LIMIT = 1, FEED = 2, PAUSE = 3, TAKE = 4, ANVIL = 5, SELECT = 10, STRIDE = 64, UPGRADE = 200;
    public static final int PRODUCT = 0, STOCK = 1, TARGET = 2, ELAPSED = 3, FUEL = 4, STOP = 5, MISSING = 6;
    private final SimpleContainerData readings = new SimpleContainerData(7 * Production.SLOTS);
    private final Station station;
    private final BlockPos pos;
    private final CabinState.Cabin cabin;
    private final Inventory inventory;
    private final WorkshopPlans.Plan plan;
    public final Sheet sheet;

    /** Only the current tier's rates and the next bill are sent, once, to the owner using the machine. */
    public record Choice(ResourceLocation id, String label, int level, int batch, int seconds, int capacity,
                         String blueprint, boolean learned, boolean available) {
        public boolean unlocked(int tier) { return available && learned && level <= tier; }
    }

    public record Sheet(boolean ammo, int tier, List<Choice> choices, Map<ResourceLocation, Integer> bill) {
        static Sheet snapshot(Production line, ServerPlayer player) {
            if (line == null) return new Sheet(false, 0, List.of(), Map.of());
            var rows = new ArrayList<Choice>();
            for (var p : line.plan().products()) {
                int preview = Math.max(line.tier(), p.level());
                boolean available = WorkshopPlans.available(line.ammo(), p.id());
                if (!available) continue;
                rows.add(new Choice(p.id(), p.label(), p.level(), p.batch(), p.seconds(preview), p.capacity(preview),
                        p.blueprint().map(ResourceLocation::toString).orElse(""), p.learned(player), true));
            }
            for (int i = 0; i < line.slots(); i++) {
                var id = line.job(i).id();
                if (id != null && rows.stream().noneMatch(row -> row.id().equals(id)))
                    rows.add(new Choice(id, id.toString(), 1, 1, 1, 0, "", false, false));
            }
            return new Sheet(line.ammo(), line.tier(), rows, line.plan().cost(line.tier()));
        }

        public int slots() { return (tier + 1) / 2; }
        public int index(ResourceLocation id) {
            for (int i = 0; i < choices.size(); i++) if (choices.get(i).id().equals(id)) return i;
            return -1;
        }

        void write(RegistryFriendlyByteBuf buf) {
            buf.writeBoolean(ammo);
            buf.writeVarInt(tier);
            buf.writeVarInt(choices.size());
            for (var p : choices) {
                buf.writeResourceLocation(p.id);
                buf.writeUtf(p.label);
                buf.writeVarInt(p.level);
                buf.writeVarInt(p.batch);
                buf.writeVarInt(p.seconds);
                buf.writeVarInt(p.capacity);
                buf.writeUtf(p.blueprint);
                buf.writeBoolean(p.learned);
                buf.writeBoolean(p.available);
            }
            buf.writeVarInt(bill.size());
            bill.forEach((id, count) -> { buf.writeResourceLocation(id); buf.writeVarInt(count); });
        }

        static Sheet read(RegistryFriendlyByteBuf buf) {
            boolean ammo = buf.readBoolean();
            int tier = buf.readVarInt();
            var choices = new ArrayList<Choice>();
            for (int n = buf.readVarInt(); n > 0; n--)
                choices.add(new Choice(buf.readResourceLocation(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readBoolean()));
            var costs = new LinkedHashMap<ResourceLocation, Integer>();
            for (int n = buf.readVarInt(); n > 0; n--) costs.put(buf.readResourceLocation(), buf.readVarInt());
            return new Sheet(ammo, tier, choices, costs);
        }
    }

    public static void register(IEventBus bus) { MENUS.register(bus); }

    static void open(ServerPlayer sp, BlockPos pos, CabinState.Cabin cabin, Station station) {
        String name = switch (station) {
            case REPAIR -> "repair";
            case AMMO -> "ammo";
            case SUPPLY -> "supply";
            default -> throw new IllegalArgumentException();
        };
        Sheet data = Sheet.snapshot(station == Station.AMMO ? cabin.ammunition : station == Station.SUPPLY ? cabin.supplies : null, sp);
        var provider = new SimpleMenuProvider((id, inv, p) -> new WorkshopMenu(id, inv, pos.immutable(), cabin, station, data),
                Component.translatable("apoc_ark.workshop." + name));
        // Server-only players have no client to receive the catalog.
        if (sp.connection.hasChannel(AdvancedOpenScreenPayload.TYPE)) sp.openMenu(provider, data::write);
        else sp.openMenu(provider);
    }

    private WorkshopMenu(int id, Inventory inventory, BlockPos pos, CabinState.Cabin cabin, Station station, Sheet data) {
        super(TYPE.get(), id);
        this.pos = pos;
        this.cabin = cabin;
        this.station = station;
        this.inventory = inventory;
        sheet = data;
        plan = station == null || station == Station.REPAIR ? null : line().plan();
        for (int row = 0; row < 4; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, (row + 1) % 4 * 9 + col, 76 + 18 * col, 143 + row * 18 + (row == 3 ? 4 : 0)));
        addDataSlots(readings);
        update();
    }

    private Production line() { return station == Station.AMMO ? cabin.ammunition : cabin.supplies; }

    private void update() {
        if (station == null) return;
        if (station == Station.REPAIR) {
            var wear = GunWear.get();
            var item = inventory.getSelected();
            readings.set(STOCK, wear.wears(item) ? (int)Math.round(1000 * wear.left(item)) : -1);
            readings.set(TARGET, (int)Math.round(1000 * wear.most(item)));
            readings.set(ELAPSED, inventory.selected);
            return;
        }
        for (int i = 0; i < sheet.slots(); i++) {
            var job = line().job(i);
            int base = i * 7;
            int index = sheet.index(job.id());
            readings.set(base + PRODUCT, index + 1);
            readings.set(base + STOCK, job.stock());
            readings.set(base + TARGET, job.limit());
            readings.set(base + ELAPSED, job.progress());
            readings.set(base + FUEL, job.charges());
            readings.set(base + STOP, job.paused() ? 1 : 0);
            readings.set(base + MISSING, index < 0 || !sheet.choices.get(index).unlocked(sheet.tier) ? 1 : 0);
        }
    }

    public int read(int slot, int i) { return readings.get(slot * 7 + i); }
    public Choice selected(int slot) {
        int index = read(slot, PRODUCT) - 1;
        return index < 0 ? null : sheet.choices.get(index);
    }

    @Override public void broadcastChanges() {
        update();
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player p) {
        return cabin == null || p == inventory.player && WorkshopUnit.valid(p, pos, cabin)
                && p instanceof ServerPlayer sp && station.present(sp.serverLevel(), cabin.plot())
                && (station == Station.REPAIR || plan == line().plan() && sheet.tier == line().tier());
    }

    @Override public boolean clickMenuButton(Player p, int action) {
        if (!(p instanceof ServerPlayer player) || cabin == null || !stillValid(p)
                || !getCarried().isEmpty() || !WorkshopUnit.permitted(p)) return false;
        if (station == Station.REPAIR) {
            if (action != ANVIL) return false;
            WorkshopUnit.anvil(player, pos, cabin);
            return true;
        }
        Production line = line();
        if (action == UPGRADE) {
            if (!line.upgrade(inventory)) return false;
            CabinState.get(player.server).setDirty();
            station.run(player.serverLevel(), cabin, line, player, false);
            open(player, pos, cabin, station);
            return true;
        }
        if (action < 0 || action >= line.slots() * STRIDE) return false;
        var job = line.job(action / STRIDE);
        int command = action % STRIDE;
        switch (command) {
            case LIMIT -> job.cycleTarget();
            case FEED -> {
                if (job.product() == null || !job.product().allowed(line.ammo(), line.tier(), player) || !job.feed(inventory)) return false;
            }
            case PAUSE -> job.pause();
            case TAKE -> { if (!job.collect(inventory)) return false; }
            default -> {
                int index = command - SELECT;
                if (index < 0 || index >= sheet.choices.size() || !job.select(sheet.choices.get(index).id(), player)) return false;
            }
        }
        CabinState.get(player.server).setDirty();
        station.run(player.serverLevel(), cabin, line, player, false);
        broadcastChanges();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack item = slot.getItem(), copy = item.copy();
        if (!(index < 27 ? moveItemStackTo(item, 27, 36, false) : moveItemStackTo(item, 0, 27, false)))
            return ItemStack.EMPTY;
        slot.setChanged();
        return copy;
    }
}
