package dev.apoc.companion.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Outfit;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 千两 keeping shop (design doc: the trader; the lead, 2026-12-18): she opens shop with her gun loaded; she shoots the
 * infected about her shop and they come for her; bandits she leaves be, and they her; whoever hurts her she shoots back at; she keeps to her shop; her apron's
 * lining guards her chest, not her head, and is not left when she dies; with nothing about, she helps a player down up
 * and treats herself. In mobs' arena (17 × 4 × 17 of air); apoc-medical stood in for by {@link TestMedical}.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class ShopkeeperGameTests {
    private static final String ARENA = "gametest/arena";

    private ShopkeeperGameTests() {}

    /** 千两, keeping shop where she stands at {@code x, z} of the test, with a crossbow (the tests have no TaCZ). */
    static CompanionEntity senryou(GameTestHelper h, double x, double z) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(x, 1, z));
        her.openShop(BlockPos.containing(her.position()));
        her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        return her;
    }

    private static ServerPlayer player(GameTestHelper h, double x, double z) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "sk-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
    }

    /** She opens shop as 千两: her trader's clothes, her name, her lining on, a gun, her supplies, and keeps to it. */
    @GameTest(template = ARENA)
    public static void sheOpensShop(GameTestHelper h) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(8.5, 1, 8.5));
        her.openShop(BlockPos.containing(her.position()));
        h.assertTrue(her.keepsShop() && her.outfit() == Outfit.SHOP, "she keeps no shop, or not in her trader's clothes");
        h.assertTrue(her.getCustomName() != null && her.getCustomName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents name
                && name.getKey().equals("apoc_companion.senryou"), "she is not named 千两: " + her.getCustomName());
        h.assertTrue(her.getItemBySlot(EquipmentSlot.CHEST).is(ApocCompanion.SHOP_LINING.get()), "her lining is not on");
        h.assertTrue(her.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "something guards her head");
        h.assertTrue(her.getMainHandItem().is(Items.CROSSBOW), "without TaCZ her gun is not a crossbow: " + her.getMainHandItem());
        h.assertTrue(net.minecraft.world.item.CrossbowItem.isCharged(her.getMainHandItem()), "her gun is not loaded");
        h.assertTrue(her.getRestrictCenter().equals(BlockPos.containing(her.position())) && her.getRestrictRadius() == CompanionEntity.SHOP_REACH,
                "she does not keep to her shop");
        h.assertTrue(her.getAttributeValue(Attributes.ARMOR) >= 0, "no armour");
        CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
        copy.load(her.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(copy.keepsShop() && copy.getRestrictCenter().equals(her.getRestrictCenter()), "saved and loaded, she keeps no shop there");
        her.discard();
        h.succeed();
    }

    /**
     * apoc-ark's stall brings her in by its template's marker, {@code apoc_ark:entity apoc_companion:companion west
     * {open_shop:1b}}: put where the marker was and facing that way, she opens shop there the first time she ticks, as 千两,
     * and bears the stall's mark ({@link CompanionEntity#KEEPS_SHOP}); saved before that, she still does once loaded; leaving
     * her shop takes the mark off.
     */
    @GameTest(template = ARENA)
    public static void theStallsMarkerOpensHerShop(GameTestHelper h) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        RecruitGameTests.noHires(h); // nobody has taken her on: else the marker brings none (RecruitGameTests.sheIsOneOfAKind)
        BlockPos post = h.absolutePos(new BlockPos(8, 1, 8));
        net.minecraft.nbt.CompoundTag nbt = net.minecraft.nbt.TagParser.parseTag("{open_shop:1b}");
        nbt.putString("id", "apoc_companion:companion");
        CompanionEntity her = (CompanionEntity) net.minecraft.world.entity.EntityType.loadEntityRecursive(nbt, h.getLevel(), e -> {
            e.moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 90, 0);
            return e;
        });
        h.assertTrue(her != null && !her.keepsShop(), "she keeps shop before she is anywhere");
        CompanionEntity saved = ApocCompanion.COMPANION.get().create(h.getLevel());
        saved.load(her.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        saved.setUUID(UUID.randomUUID());
        h.getLevel().addFreshEntity(her);
        h.getLevel().addFreshEntity(saved);
        h.runAfterDelay(2, () -> {
            for (CompanionEntity one : List.of(her, saved)) {
                h.assertTrue(one.keepsShop() && one.outfit() == Outfit.SHOP && one.getItemBySlot(EquipmentSlot.CHEST).is(ApocCompanion.SHOP_LINING.get()),
                        "she has not opened shop as 千两");
                h.assertTrue(one.shopOr(BlockPos.ZERO).equals(post) && one.getRestrictCenter().equals(post), "her shop is not where the marker was: " + one.shopOr(BlockPos.ZERO));
                h.assertTrue(one.getTags().contains(CompanionEntity.KEEPS_SHOP), "she does not bear the stall's mark");
            }
            her.setKeepsShop(false);
            h.assertFalse(her.getTags().contains(CompanionEntity.KEEPS_SHOP), "she bears the stall's mark though she keeps no shop");
            her.discard();
            saved.discard();
            h.succeed();
        });
    }

    /** One of the infected in her sight (behind her: she turns) she aims at and shoots; it comes for her. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void sheShootsTheInfected(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        her.setYRot(180);
        her.yBodyRot = 180;
        her.setYHeadRot(180);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 13.5));
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        int shots = her.shots();
        h.succeedWhen(() -> {
            h.assertTrue(her.threat() == shambler, "she does not see the shambler as a threat");
            h.assertTrue(her.shots() > shots, "she has not fired at it");
            h.assertTrue(shambler.getTarget() == her, "it does not come for her: " + shambler.getTarget());
            her.discard();
            shambler.discard();
        });
    }

    /** The infected come for her of themselves (she is a companion to them, as to the ark), though she has not shot at them. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void theInfectedComeForHer(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        her.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 9.5));
        h.succeedWhen(() -> {
            h.assertTrue(shambler.getTarget() == her, "it does not come for her: " + shambler.getTarget());
            h.assertTrue(her.shots() == 0, "she shot with no gun");
            her.discard();
            shambler.discard();
        });
    }

    /** A bandit beside her shop she leaves be, and it her. */
    @GameTest(template = ARENA, timeoutTicks = 120)
    public static void banditsAndSheLeaveEachOtherBe(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        Bandit bandit = Bandits.BANDIT.get().create(h.getLevel());
        net.minecraft.nbt.CompoundTag tag = bandit.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.putString("tier", BanditTier.THUG.toString());
        bandit.load(tag);
        Vec3 at = h.absoluteVec(new Vec3(8.5, 1, 9.5));
        bandit.moveTo(at.x, at.y, at.z, 180, 0);
        h.getLevel().addFreshEntity(bandit);
        int shots = her.shots();
        h.runAtTickTime(100, () -> {
            h.assertTrue(her.threat() == null && her.shots() == shots, "she shot at the bandit");
            h.assertTrue(bandit.getTarget() != her && !bandit.isFoe(her), "the bandit goes for her");
            her.discard();
            bandit.discard();
            h.succeed();
        });
    }

    /** Who hurts her she shoots back at (a player here), and they are her threat a while. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void sheShootsBackAtWhoHurtsHer(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        ServerPlayer player = player(h, 8.5, 12.5);
        h.assertTrue(her.threat() == null, "a player is her threat before hurting her");
        her.hurt(h.getLevel().damageSources().playerAttack(player), 1);
        int shots = her.shots();
        h.succeedWhen(() -> {
            h.assertTrue(her.threat() == player && her.holdsAgainst(player), "she does not hold it against them");
            h.assertTrue(her.shots() > shots, "she has not shot back");
            leave(player);
            her.discard();
        });
    }

    /** Moved off, she goes back to her shop. */
    @GameTest(template = ARENA, timeoutTicks = 300)
    public static void sheKeepsToHerShop(GameTestHelper h) {
        CompanionEntity her = senryou(h, 2.5, 2.5);
        BlockPos shop = BlockPos.containing(her.position());
        Vec3 away = h.absoluteVec(new Vec3(14.5, 1, 14.5));
        her.moveTo(away.x, away.y, away.z, 0, 0);
        h.succeedWhen(() -> {
            h.assertTrue(her.blockPosition().closerThan(shop, CompanionEntity.SHOP_REACH + 1), "she is " + Math.sqrt(her.blockPosition().distSqr(shop)) + " off her shop");
            her.discard();
        });
    }

    /** Dead, she leaves what she had, but not her lining (part of her clothes). */
    @GameTest(template = ARENA)
    public static void herLiningIsNotLeft(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 8.5);
        List<ItemStack> dropped = new ArrayList<>();
        Consumer<LivingDropsEvent> see = e -> {
            if (e.getEntity() == her) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
        };
        NeoForge.EVENT_BUS.addListener(see);
        her.hurt(h.getLevel().damageSources().generic(), 1000);
        NeoForge.EVENT_BUS.unregister(see);
        h.assertTrue(dropped.stream().noneMatch(s -> s.is(ApocCompanion.SHOP_LINING.get())), "her lining was left: " + dropped);
        h.assertTrue(dropped.stream().anyMatch(s -> s.is(Items.CROSSBOW)), "her gun was not left: " + dropped);
        h.succeed();
    }

    /** With nothing about, she goes to a player down near her shop and helps them up, the rescue clip on her. */
    @GameTest(template = ARENA, timeoutTicks = 300)
    public static void sheHelpsAPlayerUp(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        ServerPlayer player = player(h, 8.5, 9.5);
        TestMedical.DOWN.add(player);
        h.succeedWhen(() -> {
            h.assertFalse(TestMedical.DOWN.contains(player), "the player is still down");
            h.assertTrue(her.action().equals("act_revive"), "she did not play the rescue: " + her.action());
            leave(player);
            her.discard();
        });
    }

    /** Hurt with nothing about, she treats herself from her supplies, the use's motion on her; then it is gone. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void sheTreatsHerself(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 8.5);
        her.supplies().clear();
        her.supplies().add(new ItemStack(Items.PAPER, 2));
        TestMedical.HURT.add(her);
        h.succeedWhen(() -> {
            h.assertFalse(TestMedical.HURT.contains(her), "she has not treated herself");
            h.assertTrue(her.action().equals("act_med_wrap"), "she did not play the wrapping: " + her.action());
            h.assertTrue(her.supplies().stream().mapToInt(ItemStack::getCount).sum() == 1, "the use was not taken off her supplies: " + her.supplies());
            her.discard();
        });
    }

    /** With one of the infected in her sight she does not stop to treat herself. */
    @GameTest(template = ARENA, timeoutTicks = 120)
    public static void notWhileThreatened(GameTestHelper h) {
        CompanionEntity her = senryou(h, 8.5, 2.5);
        her.supplies().clear();
        her.supplies().add(new ItemStack(Items.PAPER, 1));
        TestMedical.HURT.add(her);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 13.5));
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        shambler.setInvulnerable(true);
        h.runAtTickTime(100, () -> {
            h.assertTrue(TestMedical.HURT.contains(her) && her.gun() == Doing.Gun.AIM, "she treated herself under threat, or is not aiming");
            h.assertFalse(her.action().equals("act_med_wrap"), "she began to treat herself under threat");
            TestMedical.HURT.remove(her);
            her.discard();
            shambler.discard();
            h.succeed();
        });
    }
}
