package dev.apoc.guns.calibre;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.resource.network.DataType;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.Capacities;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import java.io.IOException;
import java.io.Reader;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * One ammunition to a calibre ({@link Calibre}). The calibres are read where TaCZ reads its gun data, out of the same data
 * ({@code CommonDataManagerMixin}): there every gun whose pack gives it ammunition that is folded into a calibre takes the
 * calibre's own, and the folded ammunition is left out of TaCZ's list of it, so it is nowhere to be had. Clients are sent
 * both as TaCZ sends its data, and need not know of calibres. What there is of folded ammunition becomes the calibre's
 * where an item is read or copied ({@link #ammunition}, {@link #box}, {@link #magazine}): out of a save, into another slot;
 * and where it is, in what a player has open ({@link #open}).
 *
 * <p>Only the server reads them. In one's own world the client has the same, and converts as it does; a client of another's
 * server converts nothing, whatever it may have read of its own.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Calibres {
    private static final Logger LOG = LogUtils.getLogger();
    private static final FileToIdConverter FILES = FileToIdConverter.json("apoc_guns/calibre");
    /** TaCZ's list of ammunition, as it reads it: each file is the ammunition of its id. */
    private static final FileToIdConverter AMMO = FileToIdConverter.json("index/ammo");

    /**
     * What a piece of folded ammunition becomes.
     *
     * @param ammo  the calibre's
     * @param round the special round it becomes, if the calibre says so
     */
    public record Fold(ResourceLocation ammo, Optional<ResourceLocation> round) {}

    /** The calibres there are: what each folded ammunition becomes. */
    public record Table(Map<ResourceLocation, Fold> folds) {
        public static final Table NONE = new Table(Map.of());

        /**
         * The calibres of {@code files}, by the file they are in. Ammunition is folded once, into a calibre's own, which is
         * not folded: a file that folds a calibre's own ammunition (its own too), or what a file before it (by name) folds
         * already, is left out, with a line in the log.
         */
        public static Table of(Map<ResourceLocation, Calibre> files) {
            Set<ResourceLocation> calibres = files.values().stream().map(Calibre::ammo).collect(Collectors.toSet());
            Map<ResourceLocation, Fold> folds = new HashMap<>();
            Map<ResourceLocation, ResourceLocation> foldedBy = new HashMap<>();
            new TreeMap<>(files).forEach((file, calibre) -> {
                String wrong = null;
                for (ResourceLocation same : calibre.same()) {
                    if (calibres.contains(same)) wrong = same + " is a calibre's own";
                    else if (foldedBy.containsKey(same)) wrong = same + " is folded already, by " + foldedBy.get(same);
                    if (wrong != null) break;
                }
                if (wrong != null) {
                    LOG.error("Leaving out {} in data/*/apoc_guns/calibre: {}", file, wrong);
                    return;
                }
                for (ResourceLocation same : calibre.same()) {
                    folds.put(same, new Fold(calibre.ammo(), Optional.ofNullable(calibre.rounds().get(same))));
                    foldedBy.put(same, file);
                }
            });
            return new Table(Map.copyOf(folds));
        }

        /** What {@code ammo} becomes; null if it is not folded. */
        public Fold fold(ResourceLocation ammo) {
            return ammo == null ? null : folds.get(ammo);
        }

        /** TaCZ's gun data, where each gun of folded ammunition takes its calibre's. Those files are new copies; the rest are as they were. */
        public Map<ResourceLocation, JsonElement> guns(Map<ResourceLocation, JsonElement> files) {
            if (folds.isEmpty()) return files;
            Map<ResourceLocation, JsonElement> guns = new HashMap<>(files);
            int moved = 0;
            for (Map.Entry<ResourceLocation, JsonElement> file : files.entrySet()) {
                Fold fold = file.getValue() instanceof JsonObject data && data.get("ammo") instanceof JsonPrimitive ammo && ammo.isString()
                        ? fold(ResourceLocation.tryParse(ammo.getAsString())) : null;
                if (fold == null) continue;
                JsonObject gun = file.getValue().getAsJsonObject().deepCopy();
                gun.addProperty("ammo", fold.ammo().toString());
                guns.put(file.getKey(), gun);
                moved++;
            }
            LOG.info("{} guns take their calibre's ammunition, and {} kinds of ammunition are folded into another", moved, folds.size());
            return guns;
        }

        /** TaCZ's list of ammunition, without the folded. */
        public Map<ResourceLocation, JsonElement> unfolded(Map<ResourceLocation, JsonElement> files) {
            if (folds.isEmpty()) return files;
            Map<ResourceLocation, JsonElement> left = new HashMap<>(files);
            left.keySet().removeAll(folds.keySet());
            return left;
        }
    }

    private static volatile Table table = Table.NONE;
    /** The data {@link #table} was read out of: TaCZ loads guns and ammunition out of the same, one after the other. */
    private static volatile WeakReference<ResourceManager> readFrom = new WeakReference<>(null);
    /**
     * The server that runs in this process, if one does: that of one's own world, or the server itself. A client that has
     * none is another's server's, and may yet have calibres of its own, read for a world it began to make and did not.
     * (A field so that the GameTests can take there to be none.)
     */
    private static Supplier<MinecraftServer> server = ServerLifecycleHooks::getCurrentServer;

    private Calibres() {}

    /** The calibres there are now. */
    public static Table now() {
        return table;
    }

    /** What TaCZ is to make of {@code files}, the data of {@code type} it is loading out of {@code resources}: with calibres, if they say anything of it. */
    public static Map<ResourceLocation, JsonElement> applied(DataType type, Map<ResourceLocation, JsonElement> files, ResourceManager resources) {
        if (type == DataType.GUN_DATA) return load(resources).guns(files);
        if (type == DataType.AMMO_INDEX) return load(resources).unfolded(files);
        return files;
    }

    /**
     * The calibres of {@code resources}, read once for each load of data. A file that does not parse is left out, with a line
     * in the log; so is one whose own ammunition is not in TaCZ's list of it there ({@code data/<namespace>/index/ammo}), all
     * of it: its guns would take ammunition there is none of, and what there is of the folded would be lost.
     */
    static Table load(ResourceManager resources) {
        if (readFrom.get() == resources) return table;
        Set<ResourceLocation> ammo = AMMO.listMatchingResources(resources).keySet().stream().map(AMMO::fileToId).collect(Collectors.toSet());
        Map<ResourceLocation, Calibre> files = new HashMap<>();
        FILES.listMatchingResources(resources).forEach((path, resource) -> {
            ResourceLocation id = FILES.fileToId(path);
            try (Reader in = resource.openAsReader()) {
                DataResult<Calibre> parsed = Calibre.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in));
                parsed.error().ifPresent(error -> LOG.error("Skipping {} in data/*/apoc_guns/calibre: {}", id, error.message()));
                parsed.result().ifPresent(calibre -> {
                    if (ammo.contains(calibre.ammo())) files.put(id, calibre);
                    else LOG.error("Leaving out {} in data/*/apoc_guns/calibre: there is no {} in data/*/index/ammo", id, calibre.ammo());
                });
            } catch (IOException | JsonParseException e) {
                LOG.error("Skipping {} in data/*/apoc_guns/calibre: {}", id, e.toString());
            }
        });
        Table read = Table.of(files);
        table = read;
        readFrom = new WeakReference<>(resources);
        return read;
    }

    /**
     * What {@code ammo} becomes; null if it is not folded, or TaCZ has not the calibre's. While it reads its data again
     * ({@code /reload}) it has none at all: what became the calibre's then would be named, and made a stack of, as ammunition
     * there is not, and stay so. It waits instead till it is read or copied again.
     */
    private static Fold listed(ResourceLocation ammo) {
        Fold fold = folding().fold(ammo);
        return fold != null && TimelessAPI.getCommonAmmoIndex(fold.ammo()).isPresent() ? fold : null;
    }

    /** The calibres to convert by: none unless a server runs in this process ({@link #server}). */
    private static Table folding() {
        return server.get() == null ? Table.NONE : table;
    }

    /**
     * Ammunition that is folded into a calibre becomes the calibre's. It stays the special round it is, if it is one; else
     * it becomes the one the calibre says, if that is one of this calibre; else it is ordinary. Who made it and how many there
     * are stay: there may be more than make a stack of it now ({@link #room}).
     */
    public static void ammunition(ItemStack stack) {
        Fold fold = stack.getItem() instanceof IAmmo type ? listed(type.getAmmoId(stack)) : null;
        if (fold == null) return;
        Round was = Round.of(stack);
        Optional<ResourceLocation> round = was.special().or(() -> fold.round().filter(id -> RoundTypes.get(id).filter(made -> made.madeIn(fold.ammo())).isPresent()));
        ((IAmmo) stack.getItem()).setAmmoId(stack, fold.ammo());
        Loads.mark(stack, fold.ammo(), new Round(round, was.madeBy()));
    }

    /** An ammo box of folded ammunition is one of the calibre's; what is in it and how big it is stay. What is in one is ordinary. */
    public static void box(ItemStack box) {
        Fold fold = box.getItem() instanceof IAmmoBox type ? listed(type.getAmmoId(box)) : null;
        if (fold != null) ((IAmmoBox) box.getItem()).setAmmoId(box, fold.ammo());
    }

    /**
     * A magazine of folded ammunition is one of the calibre's, for guns of its kind, with what is in it. It is as big as it
     * was if that size of the calibre's holds what is in it; else the smallest that does, or the biggest there is. If the
     * calibre has no magazines of its kind, as none has while TaCZ reads its data again, it waits as {@link #listed} does.
     */
    public static void magazine(ItemStack stack) {
        Magazine which = MagazineItem.which(stack);
        Fold fold = which == null ? null : folding().fold(which.family().ammo());
        if (fold == null) return;
        Magazine.Family family = new Magazine.Family(fold.ammo(), which.family().kind());
        Capacities capacities = Magazines.capacities();
        if (capacities.has(family)) stack.set(ApocGuns.WHICH, new Magazine(family, capacities.sizeFor(family, which.size(), MagazineItem.in(stack).size())));
    }

    /**
     * Ammunition of which there are more than make a stack of it ({@link ItemStack#getMaxStackSize}) makes a stack of as many
     * as there are, until there are fewer. So it may be of folded ammunition: 64 of a pack's 12 gauge, of which 64 made a
     * stack, are of TaCZ's 12 gauge now, of which 36 do. Else a hopper or a chest it went into would keep 36 of them and
     * lose the rest, and the creative inventory would not take them. A copy of one that is no more than a stack is as big as
     * TaCZ makes it, and stacks with the rest.
     *
     * <p>What is split off one, and what is left of it where some is taken out, are not copies of what they are: they make a
     * stack of as many as there were when it was copied last. What a player has open is made as a copy of it would be
     * ({@link #open}), and the ammo storage block takes them for one round of their ammunition ({@link #single}); elsewhere
     * they are so till they are copied or read again.
     */
    public static void room(ItemStack stack) {
        if (stack.getCount() > stack.getMaxStackSize()) stack.set(DataComponents.MAX_STACK_SIZE, Math.min(stack.getCount(), Item.ABSOLUTE_MAX_STACK_SIZE));
    }

    /**
     * {@code sample} as one round of it is: ammunition that makes a stack of more than TaCZ makes ({@link #room}) is no
     * different from another round of its kind. Else {@code sample} itself.
     */
    public static ItemStack single(ItemStack sample) {
        if (!wider(sample)) return sample;
        ItemStack one = sample.copyWithCount(1);
        one.getItem().verifyComponentsAfterLoad(one);
        return one;
    }

    /** Whether {@code stack} is ammunition TaCZ has that makes a stack of more than TaCZ makes of it ({@link #room}). */
    private static boolean wider(ItemStack stack) {
        return stack.getItem() instanceof IAmmo type && TimelessAPI.getCommonAmmoIndex(type.getAmmoId(stack)).filter(index -> stack.getMaxStackSize() > index.getStackSize()).isPresent();
    }

    /**
     * What {@code player} has open, their inventory and any container with it, and what they hold on the cursor, becomes where
     * it is what a copy of it would be. What is of folded ammunition becomes the calibre's: not all of what is read or copied
     * does, as what was read while TaCZ had not the calibre's ammunition waits, and what was there before the calibres were
     * read again ({@code /reload}) is as it was. Ammunition that makes a stack of more than there are of it and than TaCZ
     * makes, as what is left of more than a stack does once some is taken out where it is ({@link #room}), makes TaCZ's
     * again, or one of as many as there are. Copies of what is open go to the player's client; were they not the same as what
     * the server has, it would send them again every tick.
     */
    public static void open(Player player) {
        Table folds = folding();
        AbstractContainerMenu menu = player.containerMenu;
        for (Slot slot : menu.slots) settle(slot.getItem(), folds);
        settle(menu.getCarried(), folds);
    }

    /** {@code stack} becomes where it is what a copy of it would be, if it is not that ({@link #open}). */
    private static void settle(ItemStack stack, Table folds) {
        if (folds.fold(ammo(stack)) != null || stack.getMaxStackSize() > stack.getCount() && wider(stack)) stack.getItem().verifyComponentsAfterLoad(stack);
    }

    /** The ammunition {@code stack} is, or is of, if it is ammunition, an ammo box or a magazine; else null. */
    private static ResourceLocation ammo(ItemStack stack) {
        if (stack.getItem() instanceof IAmmo type) return type.getAmmoId(stack);
        if (stack.getItem() instanceof IAmmoBox type) return type.getAmmoId(stack);
        Magazine which = MagazineItem.which(stack);
        return which == null ? null : which.family().ammo();
    }

    /** A world closes: the next may have other calibres, or be another's server, which has its own. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        table = Table.NONE;
        readFrom = new WeakReference<>(null);
    }
}
