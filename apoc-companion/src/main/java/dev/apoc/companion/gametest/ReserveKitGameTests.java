package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.reserve.Desk;
import dev.apoc.companion.reserve.Kit;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.trust.Trust;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.LoggerFactory;

/** The reserve's kits with the real guns and prices, and its trust and commissions kept by apoc-trade. */
@PrefixGameTestTemplate(false)
public final class ReserveKitGameTests {
    private static final String ARENA = "gametest/arena";

    private ReserveKitGameTests() {}

    /** Everything in the kits is a thing there is, every attachment goes on, she can carry it all, and the prices are as meant. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, batch = "reserve_goods")
    public static void theKitsAreWhatTheySay(GameTestHelper h) {
        ServerPlayer p = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            Desk desk = Desk.of(p);
            for (int k = 0; k < desk.kits().size(); k++) {
                ResourceLocation id = desk.kits().get(k).id();
                Kit kit = Kit.LOADER.get(id).orElseThrow();
                StringBuilder prices = new StringBuilder();
                for (int r = 0; r < Reserves.ROLES.size(); r++) {
                    Specialty role = Reserves.ROLES.get(r);
                    Desk.Offer o = desk.kits().get(k).offers().get(r);
                    prices.append(' ').append(role.getSerializedName()).append(' ').append(o.worth()).append("→").append(o.price());
                    // Dearer than her things, by less than she would be asked for by herself beside them.
                    h.assertTrue(o.price() > o.worth() && o.price() < o.worth() * 1.1 + 60, id + " for " + role + ": " + o.price() + " for " + o.worth());
                    h.assertTrue(k == 0 || o.price() > desk.kits().get(k - 1).offers().get(r).price(), id + " for " + role + " is no dearer than the one before");
                    for (Kit.Piece piece : kit.items()) h.assertTrue(there(piece.id()), id + " has " + piece.id() + ", which is nothing");
                    for (Kit.Piece piece : kit.also().getOrDefault(role, java.util.List.of())) h.assertTrue(there(piece.id()), id + " has " + piece.id() + ", which is nothing");
                    ItemStack gun = kit.gun(p.registryAccess(), role);
                    h.assertTrue(dev.apoc.companion.compat.tacz.TaczGuns.type(gun) != null && Shopfront.get().retail(gun) > 0, id + "'s gun for " + role);
                    for (String part : kit.guns().get(role).attachments()) {
                        h.assertTrue(dev.apoc.companion.compat.tacz.TaczGuns.attach(p.registryAccess(), dev.apoc.companion.shop.ShopGear.gun(kit.guns().get(role).id()), part),
                                part + " does not go on " + kit.guns().get(role).id());
                    }
                    CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(8.5, 1, 8.5));
                    her.setCharacter(Reserves.id(role));
                    kit.issue(her);
                    for (ItemStack thing : o.things()) {
                        int has = dev.apoc.companion.Carried.count(her, thing);
                        for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) if (her.getItemBySlot(slot).is(thing.getItem())) has += her.getItemBySlot(slot).getCount();
                        for (var slot : dev.apoc.gear.GearSlot.values()) if (dev.apoc.gear.Gear.of(her).get(slot).is(thing.getItem())) has++;
                        h.assertTrue(has >= thing.getCount(), id + " for " + role + ": of " + thing + " she has " + has);
                    }
                    her.discard();
                }
                LoggerFactory.getLogger(ReserveKitGameTests.class).info("KIT {}:{}", id.getPath(), prices);
            }
        } finally {
            RecruitGameTests.leave(p);
        }
        h.succeed();
    }

    /** With every module there; each by itself may be missing. */
    private static boolean there(ResourceLocation id) {
        return BuiltInRegistries.ITEM.containsKey(id) || !ModList.get().isLoaded(id.getNamespace());
    }

    /** One brought home earns the reserve's trust and is one of those its commissions ask for. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, batch = "reserve_trust")
    public static void oneBroughtHomeCountsWithTheReserve(GameTestHelper h) {
        ServerPlayer p = RecruitGameTests.player(h, 8.5, 11.5);
        ResourceLocation reserve = ApocTrade.id("reserve"), first = ApocTrade.id("reserve_first_tour");
        try {
            Commissions.reset(p);
            h.assertTrue(Shopfront.get().trust(p) == 1, "trusted already");
            Commission c = Commission.LOADER.get(first).orElseThrow();
            h.assertTrue(Commissions.offered(p, reserve).contains(first) || Commission.LOADER.get(first).isPresent(), "no first tour");
            h.assertTrue(Commissions.take(p, first, c).success(), "it could not be taken on");
            Shopfront.get().broughtHome(p, 200, false);
            h.assertTrue(Commissions.progress(p, first, c, 0) == 0 && Trust.get(p.server).traded(p.getUUID(), reserve) == 200, "a body counts as one alive");
            Shopfront.get().broughtHome(p, 200, true);
            h.assertTrue(Commissions.progress(p, first, c, 0) == 1, "one alive does not count");
            h.assertTrue(Shopfront.get().trust(p) == 1, "a level without the promotion");
            h.assertTrue(Commissions.act(p, reserve, first).success() && Shopfront.get().trust(p) == 2, "no second level: " + Shopfront.get().trust(p));
        } finally {
            Commissions.reset(p);
            RecruitGameTests.leave(p);
        }
        h.succeed();
    }
}
