package dev.apoc.companion.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/**
 * Taking 千两 on, and her as a companion (design doc: the trader, companions, the squad AI; the lead, 2026-12-18): she
 * joins whoever pays her price at her stall, and nobody else, nor into a full squad, and nothing is taken when she does
 * not; a player has one 千两 at most, and the stall brings one for whoever has none; as his companion she follows him, shoots who comes at him, helps him up, treats herself and
 * reloads only from what she carries, crosses to another world with him, and counts in his squad. In mobs' arena (17 × 4
 * × 17 of air); apoc-medical, apoc-trade's wallet and apoc-raid's squads stood in for ({@link TestMedical},
 * {@link TestWallet}, {@link TestSquads}).
 *
 * <p>Who has taken 千两 on is the world's ({@link Hires}), and kept from run to run: so each test that takes her on is a
 * batch of its own (batches run one after another), begins and ends with nobody taken on ({@link #noHires}).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class RecruitGameTests {
    private static final String ARENA = "gametest/arena";
    /** Her price, by default. */
    private static final long PRICE = 30000;

    private RecruitGameTests() {}

    /** Nobody has taken anyone on. */
    static void noHires(GameTestHelper h) {
        Hires hires = Hires.of(h.getLevel().getServer());
        for (Hires.Hire hire : hires.all()) hires.forget(hire.companion());
    }

    static ServerPlayer player(GameTestHelper h, double x, double z) {
        return player(h, x, z, UUID.randomUUID());
    }

    static ServerPlayer player(GameTestHelper h, double x, double z, UUID id) {
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "rc-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // TaCZ sends its gun packs to whoever joins, and takes it ill if they cannot be taken (the compat tests).
        if (net.neoforged.fml.ModList.get().isLoaded("tacz")) net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static CompanionEntity follower(ServerPlayer player) {
        UUID id = Hires.of(player.server).companionsOf(player.getUUID()).getFirst();
        return java.util.Objects.requireNonNull(dev.apoc.companion.hub.Whereabouts.find(player.server, id));
    }

    static void leave(ServerPlayer player) {
        TestWallet.BALANCES.remove(player.getUUID());
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
    }

    /** 千两 taken on by {@code owner} (as paying her does), her kit's daypack swapped for one holding {@code pack} alone. */
    private static CompanionEntity hired(GameTestHelper h, double x, double z, UUID owner, ItemStack... pack) {
        CompanionEntity her = ShopkeeperGameTests.senryou(h, x, z);
        Recruiting.join(her, owner);
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        for (ItemStack s : pack) Carried.put(her, s.copy());
        return her;
    }

    private static int arrows(CompanionEntity her) {
        return Carried.count(her, new ItemStack(Items.ARROW));
    }

    /**
     * Paid her price at her stall, she is the player's: the money taken (for {@code apoc_companion:recruit}), she keeps no
     * shop (nor the stall's mark, so the stall leaves her when it moves, nor her shop's bounds), in her field clothes, her
     * apron's lining off, her gun as it was (loaded), a daypack with two magazines' worth of rounds for it and the medicine
     * she kept shop with; the world notes her as his; saved and loaded, all of it holds. Clients are told whose she is, then
     * and once she is read back.
     */
    @GameTest(template = ARENA, batch = "recruit_pays")
    public static void sheJoinsWhoPaysHer(GameTestHelper h) {
        noHires(h);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 8.5, 8.5);
        ItemStack gun = her.getMainHandItem();
        gun.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStack(Items.ARROW)));
        ServerPlayer player = player(h, 8.5, 11.5);
        TestWallet.BALANCES.put(player.getUUID(), PRICE + 10000);
        try {
            h.assertTrue(her.getTags().contains(CompanionEntity.KEEPS_SHOP) && her.hasRestriction(), "she does not keep shop to begin with");
            h.assertTrue(Recruiting.check(player, her) == null, "she may not be taken on: " + Recruiting.check(player, her));
            Recruiting.Outcome outcome = Recruiting.hire(player, her);
            h.assertTrue(outcome == Recruiting.Outcome.HIRED, "she was not taken on: " + outcome);
            h.assertTrue(TestWallet.BALANCES.get(player.getUUID()) == 10000, "the balance is " + TestWallet.BALANCES.get(player.getUUID()) + ", not 10000");
            h.assertTrue(TestWallet.TAKEN.contains(new TestWallet.Taken(player.getUUID(), PRICE, Recruiting.ACTION)), "her price was not taken for her: " + TestWallet.TAKEN);
            h.assertTrue(her.keepsShop() && her.getOwnerUUID() == null && her.getMainHandItem() == gun, "the public stall changed");
            her = follower(player);
            h.assertTrue(player.getUUID().equals(her.getOwnerUUID()) && her.getOwner() == player, "she is not his");
            h.assertFalse(her.keepsShop() || her.getTags().contains(CompanionEntity.KEEPS_SHOP), "she keeps shop still, or bears the stall's mark");
            h.assertFalse(her.hasRestriction(), "she is kept to her shop still");
            h.assertTrue(her.outfit() == Outfit.FIELD, "she is not in her field clothes");
            h.assertTrue(her.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "her apron's lining is on still: " + her.getItemBySlot(EquipmentSlot.CHEST));
            h.assertTrue(her.getMainHandItem() != gun && CrossbowItem.isCharged(her.getMainHandItem()), "no fresh loaded weapon");
            h.assertTrue(Gear.of(her).get(GearSlot.BACKPACK).is(ApocGear.DAYPACK.get()), "she has no daypack: " + Gear.of(her).get(GearSlot.BACKPACK));
            h.assertTrue(arrows(her) == 12, "two magazines' worth of bolts are 12, she carries " + arrows(her));
            for (ItemStack s : ShopGear.supplies()) h.assertTrue(Carried.count(her, s) == s.getCount(), "her kit lacks " + s);
            h.assertTrue(her.supplies().isEmpty(), "she has her shop's supplies still: " + her.supplies());
            Hires hires = Hires.of(h.getLevel().getServer());
            h.assertTrue(hires.has(player.getUUID(), Hires.SENRYOU) && hires.companionsOf(player.getUUID()).equals(List.of(her.getUUID())), "the world does not note her as his: " + hires.all());
            h.assertTrue(her.lastLine().equals(Lines.RECRUITED), "she said nothing on joining: " + her.lastLine());
            h.assertTrue(dev.apoc.companion.squad.Sightings.mine(player, seenByClients(h, her)), "what clients are sent of her does not make her his");
            CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
            copy.load(her.saveWithoutId(new CompoundTag()));
            h.assertTrue(player.getUUID().equals(copy.getOwnerUUID()) && !copy.keepsShop() && !copy.hasRestriction() && copy.outfit() == Outfit.FIELD,
                    "saved and loaded, she is not his companion as she was");
            h.assertTrue(arrows(copy) == 12, "saved and loaded, she carries " + arrows(copy) + " bolts");
            h.assertTrue(dev.apoc.companion.squad.Sightings.mine(player, seenByClients(h, copy)), "read back (a relog), what clients are sent of her does not make her his");
        } finally {
            noHires(h);
            leave(player);
            her.discard();
        }
        h.succeed();
    }

    /**
     * Her as a client has her: a fresh one given what the server sends a client that starts to see her (her synced data),
     * as the squad key's wheel and pings ask whose she is on the client ({@code squad.Sightings.mine}).
     */
    private static CompanionEntity seenByClients(GameTestHelper h, CompanionEntity her) {
        CompanionEntity seen = ApocCompanion.COMPANION.get().create(h.getLevel());
        List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> sent = her.getEntityData().getNonDefaultValues();
        if (sent != null) seen.getEntityData().assignValues(sent);
        return seen;
    }

    /**
     * Refused, nothing is taken and she stays at her shop: too far off, short of her price by one, or someone's rule
     * refusing it (the lib's {@code PlayerActionEvent}).
     */
    @GameTest(template = ARENA, batch = "recruit_refused")
    public static void refusedTakesNothing(GameTestHelper h) {
        noHires(h);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 2.5, 2.5);
        ServerPlayer far = player(h, 14.5, 14.5), poor = player(h, 4.5, 2.5), barred = player(h, 2.5, 4.5);
        TestWallet.BALANCES.put(far.getUUID(), PRICE);
        TestWallet.BALANCES.put(poor.getUUID(), PRICE - 1);
        TestWallet.BALANCES.put(barred.getUUID(), PRICE);
        Consumer<PlayerActionEvent> rule = e -> {
            if (e.player() == barred && e.action().equals(Recruiting.ACTION)) e.deny(net.minecraft.network.chat.Component.literal("not here"));
        };
        NeoForge.EVENT_BUS.addListener(rule);
        try {
            h.assertTrue(Recruiting.hire(far, her) == Recruiting.Outcome.FAR, "taken on from " + far.distanceTo(her) + " blocks off");
            h.assertTrue(Recruiting.check(poor, her) == Recruiting.Outcome.POOR, "one short of her price passes the checks before paying");
            h.assertTrue(Recruiting.hire(poor, her) == Recruiting.Outcome.POOR, "taken on one short of her price");
            h.assertTrue(Recruiting.hire(barred, her) == Recruiting.Outcome.REFUSED, "taken on though a rule refused it");
            h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> Set.of(far.getUUID(), poor.getUUID(), barred.getUUID()).contains(t.player())), "money was taken: " + TestWallet.TAKEN);
            h.assertTrue(TestWallet.BALANCES.get(poor.getUUID()) == PRICE - 1 && TestWallet.BALANCES.get(far.getUUID()) == PRICE
                    && TestWallet.BALANCES.get(barred.getUUID()) == PRICE, "a balance changed");
            h.assertTrue(her.getOwnerUUID() == null && her.keepsShop() && her.getTags().contains(CompanionEntity.KEEPS_SHOP) && her.outfit() == Outfit.SHOP,
                    "refused, she left her shop all the same");
            h.assertTrue(Hires.of(h.getLevel().getServer()).of(her.getUUID()).isEmpty(), "refused, she is noted as taken on");
        } finally {
            NeoForge.EVENT_BUS.unregister(rule);
            noHires(h);
            for (ServerPlayer p : List.of(far, poor, barred)) leave(p);
            her.discard();
        }
        h.succeed();
    }

    /**
     * She takes a place in his squad, and a full one has none for her: three companions of his already (the cap here
     * is four, players and companions alike) is full, two is not; a team mate's companion counts too. Nothing is taken.
     */
    @GameTest(template = ARENA, batch = "recruit_full")
    public static void notIntoAFullSquad(GameTestHelper h) {
        noHires(h);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 8.5, 8.5);
        ServerPlayer player = player(h, 8.5, 11.5), mate = player(h, 2.5, 2.5);
        TestWallet.BALANCES.put(player.getUUID(), PRICE);
        Hires hires = Hires.of(h.getLevel().getServer());
        List<UUID> his = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        for (UUID c : his) hires.note(c, player.getUUID(), "gametest");
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("apoc_rc_" + UUID.randomUUID().toString().substring(0, 8));
        try {
            h.assertTrue(SquadView.get().room(player) == 0, "a squad of him and three companions has " + SquadView.get().room(player) + " places");
            h.assertTrue(Recruiting.hire(player, her) == Recruiting.Outcome.SQUAD_FULL, "she joined a full squad");
            h.assertTrue(TestWallet.BALANCES.get(player.getUUID()) == PRICE && TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(player.getUUID())),
                    "money was taken for a full squad");
            h.assertTrue(her.getOwnerUUID() == null && her.keepsShop(), "she left her shop for a full squad");
            hires.forget(his.get(0));
            h.assertTrue(Recruiting.check(player, her) == null, "two companions of his leave no place for her: " + Recruiting.check(player, her));
            board.addPlayerToTeam(player.getScoreboardName(), team);
            board.addPlayerToTeam(mate.getScoreboardName(), team);
            h.assertTrue(Recruiting.check(player, her) == Recruiting.Outcome.SQUAD_FULL, "with a team mate the squad is not full: " + SquadView.get().room(player));
        } finally {
            board.removePlayerTeam(team);
            noHires(h);
            leave(player);
            leave(mate);
            her.discard();
        }
        h.succeed();
    }

    /**
     * One 千两 to a player (the lead, 2026-12-19: 千两屋照常刷新): once she is someone's, nobody takes her from him; the
     * stall's marker brings a 千两 keeping shop all the same, after any number of hires. A player who has one is refused
     * another, told why, nothing taken; one who has none takes the new one on. His counts as his while she waits to be
     * rescued, lies in the infirmary for her fee or rests; dead for good (by {@code /kill}), she does not, and he may take
     * on another.
     */
    @GameTest(template = ARENA, batch = "recruit_one_each")
    public static void oneSenryouToAPlayer(GameTestHelper h) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        noHires(h);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 8.5, 8.5), another = ShopkeeperGameTests.senryou(h, 2.5, 2.5);
        ServerPlayer first = player(h, 8.5, 11.5), second = player(h, 4.5, 2.5);
        TestWallet.BALANCES.put(first.getUUID(), 3 * PRICE);
        TestWallet.BALANCES.put(second.getUUID(), PRICE);
        List<Entity> made = new ArrayList<>();
        Hires hires = Hires.of(h.getLevel().getServer());
        try {
            h.assertTrue(Recruiting.hire(first, her) == Recruiting.Outcome.HIRED, "the first could not take her on");
            second.moveTo(her.getX() + 2, her.getY(), her.getZ());
            h.assertTrue(Recruiting.hire(second, her) == Recruiting.Outcome.HIRED, "second player could not use the same stall");
            h.assertTrue(her.keepsShop() && TestWallet.BALANCES.get(second.getUUID()) == 0, "shared stall or payment lost");
            made.add(her);
            her = follower(first);
            made.add(follower(second));
            h.assertTrue(her != follower(second) && Recruiting.hire(second, her) == Recruiting.Outcome.NOT_FOR_HIRE, "taken on from her owner");
            first.moveTo(another.getX() + 2, another.getY(), another.getZ());
            h.assertTrue(Recruiting.hire(first, another) == Recruiting.Outcome.HAS_ONE, "a second 千两 for one who has her");
            h.assertTrue(Recruiting.told(Recruiting.Outcome.HAS_ONE, first).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                    && t.getKey().equals("apoc_companion.recruit.has_one"), "the refusal does not say why");
            h.assertTrue(TestWallet.BALANCES.get(first.getUUID()) == 2 * PRICE && another.keepsShop(), "money was taken, or she left her shop, for one who has her");
            second.moveTo(another.getX() + 2, another.getY(), another.getZ());
            h.assertTrue(Recruiting.hire(second, another) == Recruiting.Outcome.HAS_ONE, "duplicate hire at another stall");
            BlockPos post = h.absolutePos(new BlockPos(12, 1, 12));
            Entity marked = marker(h, post);
            made.add(marked);
            h.assertTrue(h.getLevel().addFreshEntity(marked) && h.getLevel().getEntity(marked.getUUID()) instanceof CompanionEntity,
                    "after two hires, the stall's marker brought no 千两");
            CompanionEntity third = (CompanionEntity) marked;
            third.openShop(third.blockPosition());
            first.moveTo(third.getX() + 2, third.getY(), third.getZ());
            for (Plight plight : List.of(Plight.AWAITING, Plight.INFIRMARY, Plight.RESTING)) {
                hires.setPlight(her.getUUID(), plight, 0, System.currentTimeMillis() + 60_000, plight != Plight.AWAITING);
                h.assertTrue(Recruiting.check(first, third) == Recruiting.Outcome.HAS_ONE, plight.getSerializedName() + ", she does not count as his");
            }
            hires.setPlight(her.getUUID(), Plight.FINE, 0, 0, false);
            her.kill();
            h.assertTrue(hires.of(her.getUUID()).isEmpty() && !hires.has(first.getUUID(), Hires.SENRYOU), "dead for good, she is his still");
            h.assertTrue(Recruiting.check(first, third) == null, "with her dead for good, he may not take on another: " + Recruiting.check(first, third));
        } finally {
            noHires(h);
            leave(first);
            leave(second);
            her.discard();
            another.discard();
            made.forEach(Entity::discard);
            h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(20)).forEach(Entity::discard);
        }
        h.succeed();
    }

    /** As apoc-ark's stall puts her in: {@code apoc_ark:entity apoc_companion:companion west {open_shop:1b}}. */
    private static Entity marker(GameTestHelper h, BlockPos post) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CompoundTag nbt = net.minecraft.nbt.TagParser.parseTag("{open_shop:1b}");
        nbt.putString("id", "apoc_companion:companion");
        return EntityType.loadEntityRecursive(nbt, h.getLevel(), e -> {
            e.moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 90, 0);
            return e;
        });
    }

    /**
     * Her rounds are what she carries: two bolts in her pack and her crossbow empty, at one of the infected (it does not
     * die), she looses exactly two, the pack empty after; out of them she stops and says so.
     */
    @GameTest(template = ARENA, batch = "recruit_rounds", timeoutTicks = 400)
    public static void sheLoadsOnlyWhatSheCarries(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 6.5, 2.5);
        CompanionEntity her = hired(h, 8.5, 2.5, owner.getUUID(), new ItemStack(Items.ARROW, 2));
        her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        // Free to fire: on his lead (the default) she would wait for him to fire first.
        dev.apoc.companion.squad.Squads.orders(owner).engage(dev.apoc.companion.squad.Engagement.FREE_FIRE);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 13.5));
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        shambler.setInvulnerable(true);
        int shots = her.shots();
        h.runAtTickTime(320, () -> {
            try {
                h.assertTrue(her.shots() - shots == 2, "with two bolts she loosed " + (her.shots() - shots));
                h.assertTrue(arrows(her) == 0, "she has " + arrows(her) + " bolts left");
                h.assertFalse(CrossbowItem.isCharged(her.getMainHandItem()), "her crossbow is loaded with nothing to load it with");
                h.assertTrue(dev.apoc.companion.speech.Speech.saidWithin(her, Lines.OUT_OF_AMMO, 320), "she did not say she is out: " + her.lastLine());
            } finally {
                noHires(h);
                leave(owner);
                her.discard();
                shambler.discard();
            }
            h.succeed();
        });
    }

    /**
     * She treats herself from what she carries, not her shop's supplies: one of her pack's papers (the stand-in's
     * bandage), and says it was the last; hurt again, with none left, she does not.
     */
    @GameTest(template = ARENA, batch = "recruit_treat", timeoutTicks = 300)
    public static void sheTreatsHerselfFromWhatSheCarries(GameTestHelper h) {
        noHires(h);
        CompanionEntity her = hired(h, 8.5, 8.5, UUID.randomUUID(), new ItemStack(Items.PAPER, 1));
        her.supplies().add(new ItemStack(Items.PAPER, 5));
        TestMedical.HURT.add(her);
        h.startSequence()
                .thenWaitUntil(() -> h.assertFalse(TestMedical.HURT.contains(her), "she has not treated herself"))
                .thenExecute(() -> {
                    h.assertTrue(Carried.count(her, new ItemStack(Items.PAPER)) == 0, "the paper she used is in her pack still");
                    h.assertTrue(her.supplies().getFirst().getCount() == 5, "she used her shop's supplies");
                    h.assertTrue(her.lastLine().equals(Lines.LOW_MEDS), "she did not say her medicine runs low: " + her.lastLine());
                    TestMedical.HURT.add(her);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(TestMedical.HURT.contains(her), "she treated herself with nothing");
                        h.assertTrue(her.supplies().getFirst().getCount() == 5, "with none of her own she used her shop's supplies");
                    } finally {
                        TestMedical.HURT.remove(her);
                        noHires(h);
                        her.discard();
                    }
                })
                .thenSucceed();
    }

    /**
     * She follows her owner from across the arena, never more than a step a tick (no teleporting), and stops near him;
     * he moves off, she follows again; standing near, she stays.
     */
    @GameTest(template = ARENA, batch = "recruit_follow", timeoutTicks = 600)
    public static void sheFollowsHerOwner(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 14.5, 14.5);
        CompanionEntity her = hired(h, 2.5, 2.5, owner.getUUID());
        double[] last = {her.getX(), her.getZ()}, most = {0};
        h.onEachTick(() -> {
            if (her.isRemoved()) return;
            most[0] = Math.max(most[0], Math.hypot(her.getX() - last[0], her.getZ() - last[1]));
            last[0] = her.getX();
            last[1] = her.getZ();
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(her.distanceTo(owner) <= FOLLOW_NEAR, "she is " + her.distanceTo(owner) + " blocks from him"))
                .thenExecute(() -> {
                    Vec3 to = h.absoluteVec(new Vec3(2.5, 1, 14.5));
                    owner.teleportTo(to.x, to.y, to.z);
                })
                .thenWaitUntil(() -> h.assertTrue(her.distanceTo(owner) <= FOLLOW_NEAR, "she is " + her.distanceTo(owner) + " blocks from him after he moved"))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(her.distanceTo(owner) <= FOLLOW_NEAR, "standing near him, she wandered off");
                        h.assertTrue(most[0] < 1, "she went " + most[0] + " blocks in a tick");
                    } finally {
                        noHires(h);
                        leave(owner);
                        her.discard();
                    }
                })
                .thenSucceed();
    }

    /** Where she stops following, and a little: within this of him (blocks). */
    private static final double FOLLOW_NEAR = 6.5;

    /** Her owner down across the arena, she goes to him and helps him up, the rescue clip on her. */
    @GameTest(template = ARENA, batch = "recruit_help", timeoutTicks = 400)
    public static void sheHelpsHerOwnerUp(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 12.5, 12.5);
        CompanionEntity her = hired(h, 2.5, 2.5, owner.getUUID());
        TestMedical.DOWN.add(owner);
        h.succeedWhen(() -> {
            h.assertFalse(TestMedical.DOWN.contains(owner), "her owner is still down");
            h.assertTrue(her.action().equals("act_revive"), "she did not play the rescue: " + her.action());
            noHires(h);
            leave(owner);
            her.discard();
        });
    }

    /**
     * She shoots who hurts her owner: a villager standing by (the test server allows no harm between players) is no
     * threat, nor a player who leaves them alone, until the villager hits her owner. Her owner hitting her is not held
     * against him.
     */
    @GameTest(template = ARENA, batch = "recruit_cover", timeoutTicks = 300)
    public static void sheShootsWhoHurtsHerOwner(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 8.5, 4.5), stranger = player(h, 2.5, 12.5);
        CompanionEntity her = hired(h, 8.5, 2.5, owner.getUUID(), new ItemStack(Items.ARROW, 10));
        her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        net.minecraft.world.entity.npc.Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 1, 12.5));
        villager.setNoAi(true);
        h.assertTrue(her.threat() == null, "someone who left them alone is her threat");
        her.hurt(h.getLevel().damageSources().playerAttack(owner), 1);
        h.assertFalse(her.holdsAgainst(owner), "she holds it against her owner that he hurt her");
        int[] shots = {0};
        h.startSequence()
                .thenIdle(SPAWN_SAFE)
                .thenExecute(() -> {
                    h.assertTrue(her.threat() == null && her.shots() == 0, "she shot before anyone hurt her owner");
                    h.assertTrue(owner.hurt(h.getLevel().damageSources().mobAttack(villager), 1), "the villager could not hurt her owner");
                    shots[0] = her.shots();
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(her.holdsAgainst(villager) && her.threat() == villager, "she does not hold it against who hurt her owner");
                    h.assertTrue(her.shots() > shots[0], "she has not shot at it");
                })
                .thenExecute(() -> {
                    try {
                        h.assertFalse(her.holdsAgainst(stranger), "she holds something against a player who left them alone");
                    } finally {
                        noHires(h);
                        leave(owner);
                        leave(stranger);
                        her.discard();
                        villager.discard();
                    }
                })
                .thenSucceed();
    }

    /** How long a player just in the world cannot be hurt (vanilla's spawn protection, 60 ticks), and a little. */
    private static final int SPAWN_SAFE = 65;

    /**
     * The ark takes her along as any companion (apoc-ark's {@code Companions}: in {@code #apoc:companion}, his by
     * {@link OwnableEntity}, following: not kept to a home area, within 20 blocks), by a change of world rebuilt from her
     * saved data: there she is his still, in the clothes she had, with what she wore, held and carried, and follows him.
     * The nether stands in for the ark, as in ark's own tests.
     */
    @GameTest(template = ARENA, batch = "recruit_travel", timeoutTicks = 600)
    public static void sheCrossesWorldsWithHerOwner(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 3.5, 3.5);
        CompanionEntity her = hired(h, 5.5, 3.5, owner.getUUID(), new ItemStack(Items.ARROW, 12), new ItemStack(Items.PAPER, 3));
        her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        her.setOutfit(Outfit.BEACH);
        UUID id = her.getUUID();
        h.assertTrue(her.getType().is(ApocTags.Entities.COMPANION), "she is not in #apoc:companion");
        h.assertTrue(her instanceof OwnableEntity o && owner.getUUID().equals(o.getOwnerUUID()), "the ark does not see her as his");
        h.assertFalse(her.hasRestriction(), "kept to an area, the ark would leave her");
        h.assertTrue(her.distanceTo(owner) <= 8, "she is out of the ark's reach");
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        Vec3 arrive = new Vec3(8.5, 200, 8.5);
        BlockPos floor = BlockPos.containing(arrive).below();
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4))) {
            nether.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
            nether.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 3);
            nether.setBlock(p.above(2), Blocks.AIR.defaultBlockState(), 3);
        }
        owner.teleportTo(nether, arrive.x, arrive.y, arrive.z, Set.of(), 0, 0);
        her.changeDimension(new DimensionTransition(nether, owner.position().add(2, 0, 0), Vec3.ZERO, her.getYRot(), her.getXRot(), DimensionTransition.DO_NOTHING));
        h.assertTrue(her.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION, "she did not leave");
        h.succeedWhen(() -> {
            rest();
            h.assertTrue(nether.getEntity(id) instanceof CompanionEntity, "she has not arrived");
            CompanionEntity there = (CompanionEntity) nether.getEntity(id);
            h.assertTrue(owner.getUUID().equals(there.getOwnerUUID()) && there.getOwner() == owner, "there she is not his");
            h.assertTrue(there.outfit() == Outfit.BEACH && !there.keepsShop(), "there she is in other clothes, or keeps shop");
            h.assertTrue(there.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && there.getMainHandItem().is(Items.CROSSBOW), "there she lost what she wore or held");
            h.assertTrue(Gear.of(there).get(GearSlot.BACKPACK).is(ApocGear.DAYPACK.get()) && arrows(there) == 12
                    && Carried.count(there, new ItemStack(Items.PAPER)) == 3, "there she lost what she carried");
            h.assertTrue(Hires.of(h.getLevel().getServer()).companionsOf(owner.getUUID()).equals(List.of(id)), "there the world does not note her as his");
            noHires(h);
            leave(owner);
            there.discard();
        });
    }

    /** 5 ms of real time a waiting tick: chunks come in on other threads, and the test server does not wait between ticks. */
    static void rest() {
        long until = System.nanoTime() + 5_000_000L;
        for (long left = 5_000_000L; left > 0; left = until - System.nanoTime()) LockSupport.parkNanos(left);
    }

    /**
     * She is in her owner's squad (the lib's {@code CompanionQuery} and {@code SquadView}): his companion, with him and his
     * team mate, not with a stranger, and she takes a place in it. Dead, she is nobody's and takes none.
     */
    @GameTest(template = ARENA, batch = "recruit_squad")
    public static void sheIsInHerOwnersSquad(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 8.5, 11.5), mate = player(h, 4.5, 4.5), stranger = player(h, 12.5, 4.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("apoc_rc_" + UUID.randomUUID().toString().substring(0, 8));
        try {
            board.addPlayerToTeam(owner.getScoreboardName(), team);
            board.addPlayerToTeam(mate.getScoreboardName(), team);
            h.assertTrue(owner.getUUID().equals(CompanionQuery.get().ownerOf(her)), "the query does not know her owner");
            h.assertTrue(CompanionQuery.get().companionsOf(owner.getUUID()).equals(List.of(her.getUUID())), "the query does not know his companion");
            SquadView squads = SquadView.get();
            h.assertTrue(squads.sameSquad(her, owner) && squads.sameSquad(owner, her), "she is not in her owner's squad");
            h.assertTrue(squads.sameSquad(her, mate), "she is not in his team mate's squad");
            h.assertFalse(squads.sameSquad(her, stranger), "she is in a stranger's squad");
            h.assertTrue(squads.room(owner) == TestSquads.CAP - 3, "him, his mate and her leave " + squads.room(owner) + " places");
            her.kill();
            h.assertTrue(CompanionQuery.get().companionsOf(owner.getUUID()).isEmpty() && squads.room(owner) == TestSquads.CAP - 2, "dead, she takes a place still");
        } finally {
            board.removePlayerTeam(team);
            noHires(h);
            for (ServerPlayer p : List.of(owner, mate, stranger)) leave(p);
            her.discard();
            h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(20)).forEach(Entity::discard);
        }
        h.succeed();
    }

    /**
     * Her screen is her owner's: he may use it and change her look (her trader's clothes: what she wears guards her all
     * the same); another player only gets a greeting.
     */
    @GameTest(template = ARENA, batch = "recruit_look")
    public static void herScreenIsHerOwners(GameTestHelper h) {
        noHires(h);
        ServerPlayer owner = player(h, 8.5, 10.5), stranger = player(h, 10.5, 8.5);
        CompanionEntity her = hired(h, 8.5, 8.5, owner.getUUID());
        her.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        CompanionMenu menu = new CompanionMenu(1, owner.getInventory(), her);
        int[] armour = {0};
        // What she wears counts once she has ticked with it on (vanilla sees to her attributes then).
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    armour[0] = her.getArmorValue();
                    h.assertTrue(armour[0] > 0, "her chestplate does not guard her");
                    h.assertTrue(menu.stillValid(owner), "her screen is not her owner's to use");
                    h.assertFalse(menu.stillValid(stranger), "her screen is a stranger's to use");
                    h.assertFalse(menu.clickMenuButton(stranger, CompanionMenu.outfitButton(Outfit.SHOP)) || her.outfit() != Outfit.FIELD, "a stranger changed her look");
                    h.assertTrue(menu.clickMenuButton(owner, CompanionMenu.outfitButton(Outfit.SHOP)) && her.outfit() == Outfit.SHOP, "her owner could not change her look");
                    h.assertTrue(her.lastLine().equals(Lines.OUTFIT_SHOP), "she said nothing of her trader's clothes: " + her.lastLine());
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(her.getArmorValue() == armour[0], "in her trader's clothes her armour is " + her.getArmorValue() + ", not " + armour[0]);
                        int actions = her.actions();
                        her.interact(stranger, InteractionHand.MAIN_HAND);
                        h.assertFalse(stranger.containerMenu instanceof CompanionMenu, "a stranger opened her screen");
                        h.assertTrue(her.actions() > actions && her.action().equals("act_greet"), "she did not greet the stranger");
                    } finally {
                        noHires(h);
                        leave(owner);
                        leave(stranger);
                        her.discard();
                    }
                })
                .thenSucceed();
    }

    /** {@code /apoc_companion recruit <companion> <player>}: an operator makes her his, for nothing, as paying her would. */
    @GameTest(template = ARENA, batch = "recruit_command")
    public static void anOperatorCanMakeHerHis(GameTestHelper h) {
        noHires(h);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 8.5, 8.5);
        ServerPlayer player = player(h, 14.5, 14.5);
        try {
            MinecraftServer server = h.getLevel().getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput().withPermission(4),
                    "apoc_companion recruit " + her.getUUID() + " " + player.getScoreboardName());
            h.assertTrue(her.keepsShop() && her.getOwnerUUID() == null, "the command took the vendor");
            h.assertTrue(Recruiting.grant(player, her) == Recruiting.Outcome.HAS_ONE, "duplicate operator grant");
            her = follower(player);
            h.assertTrue(player.getUUID().equals(her.getOwnerUUID()) && !her.keepsShop() && her.outfit() == Outfit.FIELD, "the command did not make her his");
            h.assertTrue(Hires.of(server).companionsOf(player.getUUID()).equals(List.of(her.getUUID())), "the world does not note her as his");
            h.assertTrue(TestWallet.TAKEN.stream().noneMatch(t -> t.player().equals(player.getUUID())), "the command took money");
        } finally {
            noHires(h);
            leave(player);
            her.discard();
        }
        h.succeed();
    }
}
