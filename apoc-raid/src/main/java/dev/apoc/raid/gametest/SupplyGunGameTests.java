package dev.apoc.raid.gametest;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.compat.guns.MagazineLoot;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyCrate;
import dev.apoc.raid.supply.SupplyKit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** With apoc-guns and Timeless and Classics Zero installed ({@link GunModTests}): what the ark sends for real guns. */
@PrefixGameTestTemplate(false)
public final class SupplyGunGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation ROUND = ResourceLocation.fromNamespaceAndPath("apoc_guns", "round");

    private SupplyGunGameTests() {}

    private static ResourceLocation ammo(ItemStack gun) {
        return TimelessAPI.getCommonGunIndex(IGun.getIGunOrNull(gun).getGunId(gun)).orElseThrow().getGunData().getAmmoId();
    }

    /** Which special rounds are in {@code magazine}. */
    private static Optional<ResourceLocation> in(ItemStack magazine) {
        return in(magazine, BuiltInRegistries.DATA_COMPONENT_TYPE.get(MagazineLoot.LOADED));
    }

    private static <T> Optional<ResourceLocation> in(ItemStack magazine, DataComponentType<T> loaded) {
        JsonObject first = loaded.codecOrThrow().encodeStart(JsonOps.INSTANCE, magazine.get(loaded)).getOrThrow().getAsJsonArray().get(0).getAsJsonObject();
        return first.has("round") ? Optional.of(ResourceLocation.parse(first.get("round").getAsString())) : Optional.empty();
    }

    /**
     * An SMG and a pistol of one calibre take different magazines. The pod is packed while a companion holds her SMG; by the
     * time it is down she has her pistol in hand and the SMG in the other: the SMG's magazines are for her all the same, and
     * the pistol of one who has no such SMG gets him none of them.
     */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", skyAccess = true, timeoutTicks = 2 * TestWaits.TIMEOUT)
    public static void herSidearmLosesHerNoMagazines(GameTestHelper h) {
        Map<String, ItemStack> guns = new TreeMap<>();
        for (LootPool pool : LootPool.LOADER.entries().values()) {
            for (LootPool.Entry entry : pool.items()) {
                IGun gun = IGun.getIGunOrNull(entry.item());
                if (gun != null) guns.put(gun.getGunId(entry.item()).toString(), entry.item());
            }
        }
        ItemStack smg = guns.get("tacz:hk_mp5a5"), pistol = guns.get("tacz:glock_17");
        h.assertTrue(smg != null && pistol != null && ammo(smg).equals(ammo(pistol)), "this test is for an SMG and a pistol of one calibre: " + guns.keySet());
        ServerPlayer player = ExtractionGameTests.onSortie(h, h.absolutePos(BlockPos.ZERO), 1.5, 0, 1.5);
        Husk her = GunModTests.gunner(h), other = GunModTests.gunner(h);
        her.setInvulnerable(true);
        other.setInvulnerable(true);
        her.setItemInHand(InteractionHand.MAIN_HAND, smg.copy());
        other.setItemInHand(InteractionHand.MAIN_HAND, pistol.copy());
        StandInCompanions.give(player.getUUID(), List.of(her.getUUID(), other.getUUID()));
        Drop drop = Supplies.callPod(player, ApocRaid.id("green"), SupplyKit.LOADER.entries().get(ApocRaid.id("green")), RaidConfig.pods());
        new TestWaits.Steps(h, () -> {
            StandInCompanions.clear(player.getUUID());
            her.discard();
            other.discard();
            RaidTestPlayers.leave(player);
            SupplyGameTests.end(h, drop);
        }).then(() -> SupplyGameTests.down(h.getLevel(), drop), "no pod", () -> {
            her.setItemInHand(InteractionHand.MAIN_HAND, pistol.copy());
            her.setItemInHand(InteractionHand.OFF_HAND, smg.copy());
            SupplyCrate pod = SupplyGameTests.crate(h.getLevel(), drop).orElseThrow();
            List<SupplyPod.Offer> magazines = SupplyPod.get().offers(player, pod).stream()
                    .filter(o -> o.kind() == SupplyPod.Kind.AMMO && LootByValue.holds(o.sample()) > 0).toList();
            boolean smgs = false, pistols = false;
            for (SupplyPod.Offer offer : magazines) {
                boolean forSmg = MagazineGameTests.which(offer.sample()).contains(" smg ");
                smgs |= forSmg;
                pistols |= !forSmg;
                h.assertTrue(offer.eligible().contains(her.getUUID()), "with both guns on her, a magazine is not for her: " + MagazineGameTests.which(offer.sample()));
                h.assertTrue(offer.eligible().contains(other.getUUID()) == !forSmg, "with a pistol only, " + MagazineGameTests.which(offer.sample()) + " is " + (forSmg ? "" : "not ") + "for him");
            }
            h.assertTrue(smgs && pistols, "there are not magazines for both: " + magazines);
        }).succeed();
    }

    /**
     * Every gun there is to be found is known by its ammunition; each kit has rounds it fires, and magazines it takes if it
     * takes any, for about what the kit's ammunition is worth; special ones in the better two, if there are any for it.
     */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty")
    public static void everyGunIsSupplied(GameTestHelper h) {
        DataComponentType<?> round = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ROUND);
        Map<String, ItemStack> guns = new TreeMap<>();
        for (LootPool pool : LootPool.LOADER.entries().values()) {
            for (LootPool.Entry entry : pool.items()) {
                IGun gun = IGun.getIGunOrNull(entry.item());
                if (gun != null) guns.put(gun.getGunId(entry.item()).toString(), entry.item());
            }
        }
        h.assertTrue(guns.size() > 50, "there are " + guns.size() + " guns");
        RandomSource random = RandomSource.create(5);
        Husk gunner = GunModTests.gunner(h);
        TreeSet<String> loose = new TreeSet<>(), ordinary = new TreeSet<>();
        try {
            for (Map.Entry<String, ItemStack> one : guns.entrySet()) {
                gunner.setItemInHand(InteractionHand.MAIN_HAND, one.getValue().copy());
                for (int several = 1; several <= 8; several++) {
                    int last = 0;
                    for (String name : List.of("green", "blue", "gold")) {
                        SupplyKit kit = SupplyKit.LOADER.entries().get(ApocRaid.id(name));
                        int magazines = new SupplyKit(kit.colour(), kit.ammo(), List.of(), List.of()).fill(Collections.nCopies(several, gunner), 0, random).stream()
                                .filter(stack -> !(stack.getItem() instanceof IAmmo)).mapToInt(ItemStack::getCount).sum();
                        h.assertTrue(magazines >= last, name + " has " + magazines + " magazines for " + several + " of " + one.getKey() + ", the one below " + last);
                        last = magazines;
                    }
                }
                for (Map.Entry<ResourceLocation, SupplyKit> kit : SupplyKit.LOADER.entries().entrySet()) {
                    String which = kit.getKey().getPath() + " for " + one.getKey();
                    SupplyKit only = new SupplyKit(kit.getValue().colour(), kit.getValue().ammo(), List.of(), List.of());
                    List<ItemStack> all = only.fill(List.of(gunner), 0, random);
                    double worth = 0, special = 0;
                    int magazines = 0;
                    for (ItemStack stack : all) {
                        worth += LootByValue.worth(stack);
                        if (stack.getItem() instanceof IAmmo ammo) {
                            h.assertTrue(ammo.getAmmoId(stack).equals(ammo(one.getValue())), which + ": " + ammo.getAmmoId(stack));
                            if (stack.has(round)) special += LootByValue.worth(stack);
                        } else {
                            h.assertTrue(MagazineGameTests.which(stack).startsWith(ammo(one.getValue()) + " ") && MagazineLoot.rounds(stack) > 0, which + ": the magazine " + stack.getComponents());
                            magazines += stack.getCount();
                            // The table has one price for it, whatever is in it, and for a few less than what is.
                            ItemStack plain = LootByValue.round(one.getValue()), marked = plain.copy();
                            in(stack).ifPresent(kind -> GunRounds.get().mark(marked, kind));
                            double dearer = MagazineLoot.rounds(stack) * (LootByValue.worth(marked) - LootByValue.worth(plain));
                            worth += dearer + Math.max(0, MagazineLoot.rounds(stack) * LootByValue.worth(plain) - LootByValue.worth(stack));
                            if (in(stack).isPresent()) special += MagazineLoot.rounds(stack) * LootByValue.worth(marked);
                        }
                    }
                    double each = LootByValue.worth(LootByValue.round(one.getValue()));
                    h.assertTrue(Math.abs(worth - only.ammo().worth()) <= 0.1 * only.ammo().worth() + 2.5 * each, which + " is worth " + worth + ": " + all);
                    h.assertTrue(magazines <= only.ammo().magazines(), which + ": " + magazines + " magazines");
                    if (magazines == 0) loose.add(one.getKey());
                    if (only.ammo().special() > 0 && special == 0) ordinary.add(one.getKey());
                    h.assertTrue(only.ammo().special() > 0 || special == 0, which + " has special rounds");
                    if (List.of("tacz:glock_17", "tacz:ak47", "tacz:m870", "tacz:kar98", "tacz:rpg7", "tacz:m249").contains(one.getKey())) LOG.info("{}, {} each: {}, special {}: {}", which, each, worth, special,
                            all.stream().map(s -> s.getCount() + " " + (s.getItem() instanceof IAmmo a ? a.getAmmoId(s) + (s.has(round) ? " " + s.get(round) : "") : MagazineLoot.rounds(s) + " " + in(s) + " in " + MagazineGameTests.which(s))).toList());
                }
            }
        } finally {
            gunner.discard();
        }
        LOG.info("without magazines: {}; without special rounds: {}", loose, ordinary);
        h.assertTrue(!loose.contains("tacz:glock_17") && !loose.contains("tacz:ak47") && loose.contains("tacz:kar98") && loose.contains("tacz:m870"), "without magazines: " + loose);
        h.assertTrue(!ordinary.contains("tacz:glock_17") && !ordinary.contains("tacz:ak47") && !ordinary.contains("tacz:m870"), "without special rounds: " + ordinary);
        h.succeed();
    }
}
