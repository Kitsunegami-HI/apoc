package dev.apoc.guns.gametest;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.time.GunTime;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.service.GunRounds;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * One not a player loads TaCZ's own guns out of what she carries and fires them, as apoc-mobs' {@code TaczGun} has a
 * companion (or any mob that carries its own rounds) do it ({@link #load}), and as TaCZ fires anyone's ({@link #fire}). Husks
 * stand in for her: the hired ones for a companion someone owns ({@link TestCompanions}).
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class MobLoadGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point"), SUBSONIC = ApocGuns.id("subsonic");
    /** Longer than any gun takes to draw, or between two shots, in milliseconds. */
    private static final long LONG_AGO = 60_000;

    private MobLoadGameTests() {}

    /**
     * A companion with an empty M4A1 (it takes magazines) and nothing but loose armour-piercing rounds: they count as rounds
     * for it, she fills its magazine with them by hand, one is chambered, and the gun knows they are armour-piercing; she
     * fires them as such.
     */
    @GameTest(template = "gametest/empty", batch = "mob_load", timeoutTicks = 200)
    public static void onlySpecialRoundsSheLoadsAndFiresThem(GameTestHelper h) {
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        ItemStack gun = armed(h, her, "m4a1", 0, false);
        ItemStackHandler carried = carrying(ammo(gun, AP, 40));
        h.assertTrue(rounds(gun, carried) == 40, "of what she carries " + rounds(gun, carried) + " are rounds for it");
        int took = load(her, carried);
        h.assertTrue(took == 30 && count(gun) == 30 && chambered(gun), "she took " + took + ", it has " + count(gun) + ", chambered " + chambered(gun));
        h.assertTrue(loaded(gun).equals(RoundGameTests.rounds(AP, 30)), "loaded: " + loaded(gun));
        h.assertTrue(carried.getStackInSlot(0).getCount() == 10, "she has left " + carried.getStackInSlot(0));
        fire(h, her, 3, fired -> {
            h.assertTrue(fired.equals(List.of("armor_piercing", "armor_piercing", "armor_piercing")), "fired: " + fired);
            h.assertTrue(loaded(gun).equals(RoundGameTests.rounds(AP, 27)), "loaded after three: " + loaded(gun));
        });
    }

    /**
     * Mixed: hollow points, an ammo box and armour-piercing rounds someone made, by hand into an M4A1 with four in its
     * magazine and none in its chamber (as a jam cleared leaves it). They go in as into a magazine a player fills: each on
     * top of the last, the box's ordinary; who made them stays; the last in is chambered and fired first.
     */
    @GameTest(template = "gametest/empty", batch = "mob_load", timeoutTicks = 200)
    public static void mixedRoundsGoInAsIntoAMagazine(GameTestHelper h) {
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        ItemStack gun = armed(h, her, "m4a1", 4, false);
        Round bobs = new Round(Optional.of(AP), Optional.of("Bob"));
        ItemStackHandler carried = carrying(ammo(gun, HP, 2), box(gun, 3), Loads.ammunition(Loads.ammo(gun), bobs, 30));
        h.assertTrue(rounds(gun, carried) == 35, "of what she carries " + rounds(gun, carried) + " are rounds for it");
        int took = load(her, carried);
        h.assertTrue(took == 26 && count(gun) == 30 && chambered(gun), "she took " + took + ", it has " + count(gun) + ", chambered " + chambered(gun));
        Rounds should = Rounds.of(bobs, 21).then(RoundGameTests.rounds(null, 3, HP, 2, null, 4));
        h.assertTrue(loaded(gun).equals(should), "loaded: " + loaded(gun));
        h.assertTrue(carried.getStackInSlot(0).isEmpty() && carried.getStackInSlot(2).getCount() == 9, "she has left " + carried.getStackInSlot(0) + ", " + carried.getStackInSlot(2));
        fire(h, her, 1, fired -> h.assertTrue(fired.equals(List.of("armor_piercing")), "fired: " + fired));
    }

    /**
     * Any mob's revolver (loose rounds, taken by TaCZ's own search as a player's are): subsonic rounds, then ordinary
     * ones. The gun knows what went in as soon as it is loaded, so a copy of it (put in her rig and drawn again, saved and
     * read) has them too, and fires them last in, first out.
     */
    @GameTest(template = "gametest/empty", batch = "mob_load", timeoutTicks = 200)
    public static void whatTheSearchTookIsKnownAtOnce(GameTestHelper h) {
        Husk it = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        ItemStack gun = armed(h, it, "rhino357", 0, false);
        ItemStackHandler carried = carrying(ammo(gun, SUBSONIC, 3), ammo(gun, null, 10));
        int took = load(it, carried);
        h.assertTrue(took == 6 && count(gun) == 6, "it took " + took + ", it has " + count(gun));
        h.assertTrue(loaded(gun).equals(RoundGameTests.rounds(null, 3, SUBSONIC, 3)), "loaded: " + loaded(gun));
        ItemStack copy = gun.copy();
        it.setItemInHand(InteractionHand.MAIN_HAND, copy);
        fire(h, it, 4, fired -> h.assertTrue(fired.equals(List.of("", "", "", "subsonic")), "fired: " + fired));
    }

    /** A companion's M4A1 is changed for the fullest magazine she carries, as a player's is; the rounds in it go with it. */
    @GameTest(template = "gametest/empty", batch = "mob_load", timeoutTicks = 200)
    public static void aFullerMagazineGoesIn(GameTestHelper h) {
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        ItemStack gun = armed(h, her, "m4a1", 0, false);
        Magazine.Family rifle = new Magazine.Family(Loads.ammo(gun), "rifle");
        ItemStackHandler carried = carrying(ammo(gun, AP, 40), MagazineItem.of(new Magazine(rifle, Magazine.Size.STANDARD), RoundGameTests.rounds(HP, 10, null, 20)));
        int took = load(her, carried);
        h.assertTrue(took == 30 && count(gun) == 30 && chambered(gun), "she took " + took + ", it has " + count(gun) + ", chambered " + chambered(gun));
        h.assertTrue(loaded(gun).equals(RoundGameTests.rounds(HP, 10, null, 20)), "loaded: " + loaded(gun));
        h.assertTrue(carried.getStackInSlot(0).getCount() == 40 && MagazineItem.in(carried.getStackInSlot(1)).size() == 0, "she has left " + carried.getStackInSlot(0)
                + ", " + MagazineItem.in(carried.getStackInSlot(1)));
        fire(h, her, 1, fired -> h.assertTrue(fired.equals(List.of("hollow_point")), "fired: " + fired));
    }

    // --- as apoc-mobs' TaczGun does it

    /**
     * {@code her} loads the gun in her hand out of {@code from}, as {@code TaczGun.load(Mob, IItemHandler)} does: as many as
     * its magazine has room for, by TaCZ's search (rounds, boxes; a fuller magazine for a gun that takes them); if that takes
     * none, loose rounds and boxes by hand; tells lib's {@link GunRounds#loaded} what went in; then, with its chamber empty
     * and a bolt to close, one is chambered. How many.
     */
    static int load(Mob her, IItemHandler from) {
        ItemStack stack = her.getMainHandItem();
        AbstractGunItem item = (AbstractGunItem) stack.getItem();
        GunData data = data(stack);
        int room = AttachmentDataUtils.getAmmoCountWithAttachment(stack, data) - item.getCurrentAmmoCount(stack);
        if (room <= 0) return 0;
        List<ItemStack> byHand = new ArrayList<>();
        int took = item.findAndExtractInventoryAmmo(from, stack, room);
        if (took <= 0) took = byHand(from, stack, room, byHand);
        item.setCurrentAmmoCount(stack, item.getCurrentAmmoCount(stack) + took);
        GunRounds.get().loaded(stack, byHand);
        int rounds = item.getCurrentAmmoCount(stack);
        if (!item.hasBulletInBarrel(stack) && data.getBolt() != Bolt.OPEN_BOLT && rounds > 0) {
            item.setCurrentAmmoCount(stack, rounds - 1);
            item.setBulletInBarrel(stack, true);
        }
        return took;
    }

    private static int byHand(IItemHandler from, ItemStack gun, int wanted, List<ItemStack> taken) {
        int left = wanted;
        for (int i = 0; i < from.getSlots() && left > 0; i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gun, s)) {
                ItemStack out = from.extractItem(i, left, false);
                left -= out.getCount();
                if (!out.isEmpty()) taken.add(out);
            } else if (s.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gun, s)) {
                int n = box.isCreative(s) ? left : Math.min(left, box.getAmmoCount(s));
                if (n <= 0) continue;
                if (!box.isCreative(s)) box.setAmmoCount(s, box.getAmmoCount(s) - n);
                left -= n;
                ItemStack out = AmmoItemBuilder.create().setId(box.getAmmoId(s)).setCount(1).build();
                out.setCount(n);
                taken.add(out);
            }
        }
        return wanted - left;
    }

    /** Rounds for {@code gun} in {@code from}, as apoc-companion counts them: loose ones of its ammunition, and in its boxes. */
    private static int rounds(ItemStack gun, IItemHandler from) {
        int rounds = 0;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gun, s)) rounds += s.getCount();
            else if (s.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gun, s) && !box.isCreative(s)) rounds += box.getAmmoCount(s);
        }
        return rounds;
    }

    /**
     * {@code her} fires {@code shots} as {@code TaczGun.fire} has her (TaCZ's own shot, for anyone), one a tick; then
     * {@code then} is told which round each was ("" for an ordinary one). TaCZ times drawing and the wait between shots in
     * real milliseconds, and a GameTest server runs its ticks far quicker than that: before each, it is as if long enough
     * had gone by since she drew it and since her last shot.
     */
    private static void fire(GameTestHelper h, Mob her, int shots, Consumer<List<String>> then) {
        IGunOperator operator = IGunOperator.fromLivingEntity(her);
        List<String> fired = new ArrayList<>();
        Set<EntityKineticBullet> seen = new HashSet<>();
        Map<ShootResult, Integer> results = new TreeMap<>();
        h.succeedWhen(() -> {
            if (fired.size() < shots) {
                ShooterDataHolder data = operator.getDataHolder();
                data.drawTimestamp = GunTime.nowMillis() - LONG_AGO;
                data.shootTimestamp = GunTime.nowMillis() - data.baseTimestamp - LONG_AGO;
                ShootResult result = operator.shoot(() -> -90F, () -> 0F);
                results.merge(result, 1, Integer::sum);
                switch (result) {
                    case SUCCESS -> {
                        List<EntityKineticBullet> now = h.getLevel().getEntitiesOfClass(EntityKineticBullet.class, her.getBoundingBox().inflate(4),
                                b -> b.getOwner() == her && !seen.contains(b));
                        h.assertTrue(!now.isEmpty(), "a shot threw no bullet");
                        fired.add(now.getFirst().getPersistentData().getString("apoc_guns:round").replace("apoc_guns:", ""));
                        seen.addAll(now);
                        now.forEach(EntityKineticBullet::discard);
                    }
                    case NOT_DRAW -> operator.draw(her::getMainHandItem);
                    case NEED_BOLT -> operator.bolt();
                    default -> {}
                }
                h.assertTrue(fired.size() >= shots, "fired " + fired + " of " + shots + ", TaCZ said " + results);
            }
            then.accept(fired);
        });
    }

    /** One of TaCZ's own guns in {@code who}'s hand, drawn, on semi-automatic if it has that. */
    private static ItemStack armed(GameTestHelper h, Mob who, String id, int rounds, boolean chambered) {
        ItemStack gun = GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", id)).setAmmoCount(rounds).setAmmoInBarrel(chambered)
                .build(h.getLevel().registryAccess());
        AbstractGunItem item = (AbstractGunItem) gun.getItem();
        List<FireMode> modes = data(gun).getFireModeSet();
        item.setFireMode(gun, modes.contains(FireMode.SEMI) ? FireMode.SEMI : modes.getFirst());
        who.setItemInHand(InteractionHand.MAIN_HAND, gun);
        IGunOperator operator = IGunOperator.fromLivingEntity(who);
        operator.initialData();
        operator.draw(who::getMainHandItem);
        return gun;
    }

    private static ItemStackHandler carrying(ItemStack... stacks) {
        ItemStackHandler carried = new ItemStackHandler(stacks.length + 2);
        for (int i = 0; i < stacks.length; i++) carried.setStackInSlot(i, stacks[i]);
        return carried;
    }

    /** {@code count} of {@code gun}'s ammunition: of a special round, or ordinary. */
    private static ItemStack ammo(ItemStack gun, ResourceLocation round, int count) {
        return Loads.ammunition(Loads.ammo(gun), Round.of(round), count);
    }

    /** An ammo box of {@code gun}'s ammunition with {@code count} in it. */
    private static ItemStack box(ItemStack gun, int count) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, Loads.ammo(gun));
        type.setAmmoCount(box, count);
        return box;
    }

    private static GunData data(ItemStack gun) {
        return TimelessAPI.getCommonGunIndex(((AbstractGunItem) gun.getItem()).getGunId(gun)).orElseThrow().getGunData();
    }

    /** Rounds in it, the chambered one counted. */
    private static int count(ItemStack gun) {
        AbstractGunItem item = (AbstractGunItem) gun.getItem();
        return item.getCurrentAmmoCount(gun) + (chambered(gun) ? 1 : 0);
    }

    private static boolean chambered(ItemStack gun) {
        return ((AbstractGunItem) gun.getItem()).hasBulletInBarrel(gun);
    }

    private static Rounds loaded(ItemStack gun) {
        return gun.getOrDefault(ApocGuns.LOADED, Rounds.NONE);
    }
}
