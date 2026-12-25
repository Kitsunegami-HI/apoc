package dev.apoc.trade.gametest;

import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionCheck;
import dev.apoc.trade.commission.CommissionPoint;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.commission.FieldWork;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The samples of {@code docs/quest-content.md}, taken on at the merchant's, done and handed in, with the mods they are
 * about: apoc-facility's buildings, TaCZ's guns, apoc-guns' magazines and armour, apoc-mobs' bandits. The ark is the
 * tests' own ({@link TestArk}). In one batch, one after another: there is one ark. {@link CompatTests}.
 */
@PrefixGameTestTemplate(false)
public final class SampleGameTests {
    private static final String EMPTY = "gametest/empty";
    /** The chunks kept loaded for the test that is on. */
    private static final List<ChunkPos> KEPT = new ArrayList<>();

    private SampleGameTests() {}

    private static ResourceLocation id(String name) {
        return ApocTrade.id(name);
    }

    private static boolean act(ServerPlayer player, String name) {
        return Commissions.act(player, Commission.LOADER.get(id(name)).orElseThrow().faction(), id(name)).success();
    }

    /** Takes {@code name} on as a player does: it is offered at its faction's merchant. */
    private static void take(GameTestHelper h, ServerPlayer player, String name) {
        ResourceLocation faction = Commission.LOADER.get(id(name)).orElseThrow(() -> new IllegalStateException("no " + name)).faction();
        h.assertTrue(Commissions.offered(player, faction).contains(id(name)), name + " is not offered, only " + Commissions.offered(player, faction));
        h.assertTrue(act(player, name), "could not take on " + name);
    }

    private static void trust(ServerPlayer player, String faction) {
        Trust.get(player.server).add(player.getUUID(), id(faction), 100_000);
    }

    /** Puts the building {@code structure} near the test, noted as one of the world's, under the ark. */
    private static StructureStart stand(GameTestHelper h, String structure) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        StructureStart start = SpotGameTests.Land.of(level).one(ResourceLocation.parse(structure), at.offset(0, 60, 0));
        note(level, at, start);
        TestArk.moor(GlobalPos.of(level.dimension(), at), 256);
        return start;
    }

    private static void note(ServerLevel level, BlockPos at, StructureStart start) {
        LevelChunk chunk = level.getChunkAt(at);
        chunk.setAllStarts(start == null ? Map.of() : Map.of(start.getStructure(), start));
        Places.loaded(level, chunk);
        Places.forget();
    }

    private static void away(GameTestHelper h) {
        KEPT.forEach(chunk -> h.getLevel().setChunkForced(chunk.x, chunk.z, false));
        KEPT.clear();
        note(h.getLevel(), h.absolutePos(BlockPos.ZERO), null);
        TestArk.moor(null, 0);
    }

    /** Goes to {@code spot} of the building {@code name} is for, and uses what floats there. */
    private static CommissionPoint use(GameTestHelper h, ServerPlayer player, String name, String spot) {
        Site site = Commissions.site(player, id(name)).orElseThrow();
        Place place = Commission.LOADER.get(id(name)).orElseThrow().where().orElseThrow();
        BlockPos at = site.at(place, place.spots().get(spot).middle());
        // As a player who stands there keeps it loaded.
        ChunkPos chunk = new ChunkPos(at);
        if (h.getLevel().setChunkForced(chunk.x, chunk.z, true)) KEPT.add(chunk);
        h.getLevel().getChunk(at);
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        FieldWork.look(player);
        List<CommissionPoint> points = FieldWork.points(player).stream().filter(p -> p.blockPosition().equals(at)).toList();
        h.assertTrue(points.size() == 1, "at " + spot + " there are " + points);
        points.getFirst().interact(player, InteractionHand.MAIN_HAND);
        return points.getFirst();
    }

    private static void kill(GameTestHelper h, ServerPlayer player, BlockPos at) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("apoc_mobs:bandit"));
        LivingEntity bandit = (LivingEntity) type.create(h.getLevel());
        h.getLevel().getChunk(at);
        bandit.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        h.getLevel().addFreshEntity(bandit);
        bandit.hurt(h.getLevel().damageSources().playerAttack(player), 100_000);
        h.assertTrue(bandit.isDeadOrDying(), "the bandit lives");
        bandit.discard();
    }

    private static long money(ServerPlayer player) {
        return Accounts.get(player.server).total(player.getUUID());
    }

    /** Hands {@code name} in, for {@code pay}. */
    private static void handIn(GameTestHelper h, ServerPlayer player, String name, long pay) {
        long before = money(player);
        Commissions.Result result = Commissions.act(player, Commission.LOADER.get(id(name)).orElseThrow().faction(), id(name));
        h.assertTrue(result.success() && Commissions.done(player, id(name)), name + " was not taken: " + result.text().getString());
        h.assertTrue(money(player) == before + pay, name + " paid " + (money(player) - before));
    }

    /** With these mods the data hangs together. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_data")
    public static void theDataHangsTogether(GameTestHelper h) {
        List<String> problems = CommissionCheck.of(h.getLevel().getServer());
        h.assertTrue(problems.isEmpty(), String.join("; ", problems));
        h.succeed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_watch", timeoutTicks = 400)
    public static void theLastWatch(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        stand(h, "apoc_facility:bunker_desert");
        take(h, player, "military_last_watch");
        use(h, player, "military_last_watch", "guard_booth");
        // The server does not tick the test's players.
        h.onEachTick(() -> {
            FieldWork.tick(player);
            FieldWork.look(player);
        });
        h.runAfterDelay(70, () -> {
            player.getInventory().add(new ItemStack(Items.REDSTONE_TORCH));
            use(h, player, "military_last_watch", "radio_room");
        });
        h.runAfterDelay(140, () -> {
            try {
                h.assertTrue(player.getInventory().countItem(Items.REDSTONE_TORCH) == 0, "the torch was not put down");
                handIn(h, player, "military_last_watch", 180);
            } finally {
                away(h);
                TestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_records")
    public static void theCultureRecords(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            stand(h, "apoc_facility:bio_lab");
            take(h, player, "clinic_culture_records");
            use(h, player, "clinic_culture_records", "office");
            handIn(h, player, "clinic_culture_records", 150);
            h.assertTrue(player.getInventory().countItem(Items.GOLDEN_APPLE) == 2, "no apples");
        } finally {
            away(h);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_base")
    public static void theBase(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            stand(h, "apoc_facility:military_base");
            // Level 3 takes a promotion; level 2 takes one too, done here as an operator would.
            trust(player, "military");
            promote(h, player, "military_patrol");
            take(h, player, "military_base_sweep");
            BlockPos middle = Commissions.site(player, id("military_base_sweep")).orElseThrow().middle();
            kill(h, player, middle.offset(200, 0, 0));
            for (int i = 0; i < 5; i++) {
                h.assertFalse(act(player, "military_base_sweep"), "done after " + i);
                kill(h, player, middle);
            }
            handIn(h, player, "military_base_sweep", 200);
        } finally {
            away(h);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Does the promotion {@code name}, all of it at once. */
    private static void promote(GameTestHelper h, ServerPlayer player, String name) {
        take(h, player, name);
        Commissions.complete(player, id(name), Commission.LOADER.get(id(name)).orElseThrow());
        h.assertTrue(act(player, name), "no promotion by " + name);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_store")
    public static void theWinterStore(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            trust(player, "farm");
            promote(h, player, "farm_breed");
            h.assertFalse(Commissions.offered(player, id("farm")).contains(id("farm_winter_store")), "open before the melons");
            promote(h, player, "farm_melons");
            take(h, player, "farm_winter_store");
            player.getInventory().add(new ItemStack(Items.WHEAT, 64));
            h.assertTrue(act(player, "farm_winter_store") && Commissions.accepted(player, id("farm_winter_store")), "the wheat alone was not taken, or was enough");
            player.getInventory().add(new ItemStack(Items.POTATO, 32));
            handIn(h, player, "farm_winter_store", 80);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A real M4: as it comes, with one part after another, and with a magazine of 40 in it. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_gunsmith")
    public static void theGunsmith(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            trust(player, "military");
            promote(h, player, "military_patrol");
            take(h, player, "military_gunsmith_m4");
            ItemStack gun = TestPlayers.parse(h, ItemStack.CODEC, "{\"id\": \"tacz:modern_kinetic_gun\", \"components\": {\"minecraft:custom_data\": {\"GunId\": \"tacz:m4a1\", \"GunFireMode\": \"AUTO\"}}}");
            player.getInventory().setItem(0, gun);
            h.assertFalse(act(player, "military_gunsmith_m4"), "a bare one was taken");
            fit(h, gun, "tacz:scope_acog_ta31");
            fit(h, gun, "tacz:muzzle_silencer_ursus");
            h.assertFalse(act(player, "military_gunsmith_m4"), "one with 30 rounds was taken: " + GunMods.build(gun));
            ItemStack loaded = TestPlayers.parse(h, ItemStack.CODEC, "{\"id\": \"tacz:modern_kinetic_gun\", \"components\": {\"minecraft:custom_data\": "
                    + "{\"GunId\": \"tacz:m4a1\", \"GunFireMode\": \"AUTO\"}, \"apoc_guns:inserted\": \"extended\"}}");
            fit(h, loaded, "tacz:scope_acog_ta31");
            fit(h, loaded, "tacz:muzzle_silencer_ursus");
            player.getInventory().setItem(1, loaded);
            handIn(h, player, "military_gunsmith_m4", 900);
            h.assertTrue(!player.getInventory().getItem(0).isEmpty() && player.getInventory().getItem(1).isEmpty(), "the wrong gun went");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Fits {@code attachment} as the bench does: only if the gun takes it. */
    private static void fit(GameTestHelper h, ItemStack gun, String attachment) {
        ItemStack part = AttachmentItemBuilder.create().setId(ResourceLocation.parse(attachment)).build();
        IGun its = IGun.getIGunOrNull(gun);
        h.assertTrue(its.allowAttachment(gun, part), "an M4 does not take " + attachment);
        its.installAttachment(h.getLevel().registryAccess(), gun, part);
        AttachmentType type = IAttachment.getIAttachmentOrNull(part).getType(part);
        h.assertTrue(its.getAttachmentId(gun, type).equals(ResourceLocation.parse(attachment)), attachment + " did not go on");
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = EMPTY, batch = "sample_press")
    public static void thePressCard(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            take(h, player, "scavengers_press_card");
            BlockPos at = h.absolutePos(new BlockPos(1, 2, 1));
            player.setItemInHand(InteractionHand.MAIN_HAND, TestPlayers.parse(h, ItemStack.CODEC,
                    "{\"id\": \"tacz:modern_kinetic_gun\", \"components\": {\"minecraft:custom_data\": {\"GunId\": \"tacz:ak47\", \"GunFireMode\": \"AUTO\"}}}"));
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_guns:press_helmet"))));
            kill(h, player, at);
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_guns:press_vest"))));
            for (int i = 0; i < 5; i++) {
                h.assertFalse(act(player, "scavengers_press_card"), "done after " + i);
                kill(h, player, at);
            }
            handIn(h, player, "scavengers_press_card", 300);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }
}
