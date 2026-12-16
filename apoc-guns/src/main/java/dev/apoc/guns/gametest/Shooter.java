package dev.apoc.guns.gametest;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.item.ModernKineticGunScriptAPI;
import com.tacz.guns.resource.modifier.AttachmentPropertyManager;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Someone with a gun, and TaCZ's hand on it. */
final class Shooter {
    final GameTestHelper h;
    final FakePlayer player;
    final ItemStack gun;
    final AbstractGunItem item;
    final GunData data;
    final ModernKineticGunScriptAPI api = new ModernKineticGunScriptAPI();
    final List<EntityKineticBullet> bullets = new ArrayList<>();

    /** With one of TaCZ's own guns. */
    Shooter(GameTestHelper h, String id, int rounds, boolean chambered) {
        this(h, ResourceLocation.fromNamespaceAndPath("tacz", id), rounds, chambered);
    }

    Shooter(GameTestHelper h, ResourceLocation id, int rounds, boolean chambered) {
        this.h = h;
        player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "shooter"));
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        gun = GunItemBuilder.create().setId(id).setAmmoCount(rounds).setAmmoInBarrel(chambered).build(h.getLevel().registryAccess());
        item = (AbstractGunItem) gun.getItem();
        data = TimelessAPI.getCommonGunIndex(item.getGunId(gun)).orElseThrow().getGunData();
        item.setFireMode(gun, data.getFireModeSet().getFirst());
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        IGunOperator.fromLivingEntity(player).initialData();
        AttachmentPropertyManager.postChangeEvent(player, gun);
        api.setItemStack(gun);
        api.setShooter(player);
        api.setDataHolder(IGunOperator.fromLivingEntity(player).getDataHolder());
    }

    /** {@code count} of this gun's ammunition: of a special round, or ordinary. */
    ItemStack ammo(ResourceLocation round, int count) {
        return Loads.ammunition(data.getAmmoId(), Round.of(round), count);
    }

    void carry(ItemStack... stacks) {
        for (int i = 0; i < stacks.length; i++) player.getInventory().setItem(9 + i, stacks[i]);
    }

    /** The ammunition it carries, by its round. */
    Map<String, Integer> carried() {
        Map<String, Integer> carried = new TreeMap<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!(stack.getItem() instanceof IAmmo ammo)) continue;
            h.assertTrue(ammo.isAmmoOfGun(gun, stack), "it carries " + stack);
            ResourceLocation round = stack.get(ApocGuns.ROUND);
            carried.merge(round == null ? "" : round.getPath(), stack.getCount(), Integer::sum);
        }
        return carried;
    }

    /** {@code count} rounds into the magazine, as a gun's script does it. */
    void load(int count) {
        api.putAmmoInMagazine(api.consumeAmmoFromPlayer(count));
        Loads.settle(gun);
    }

    /** The one on top of the magazine into the chamber. */
    void bolt() {
        h.assertTrue(api.removeAmmoFromMagazine(1) == 1, "there is nothing to chamber");
        api.setAmmoInBarrel(true);
        Loads.settle(gun);
    }

    /** Fires, and returns which round each of the bullets is. */
    List<String> fire(int shots) {
        Set<EntityKineticBullet> before = Set.copyOf(all());
        for (int i = 0; i < shots; i++) api.shootOnce(true);
        List<EntityKineticBullet> now = all().stream().filter(b -> !before.contains(b)).toList();
        bullets.addAll(now);
        return now.stream().map(b -> b.getPersistentData().getString("apoc_guns:round").replace("apoc_guns:", "")).toList();
    }

    private List<EntityKineticBullet> all() {
        return h.getLevel().getEntitiesOfClass(EntityKineticBullet.class, AABB.ofSize(player.position(), 8, 8, 8), b -> b.getOwner() == player);
    }

    /** What the gun makes of {@code value}, its {@code what}, as it is about to fire. */
    float value(String what, float value) {
        return item.modifyProperty(IGunOperator.fromLivingEntity(player).getDataHolder(), gun, player, what, Float.class, value);
    }

    /** The same, of one of its whole numbers. */
    int whole(String what, int value) {
        return item.modifyProperty(IGunOperator.fromLivingEntity(player).getDataHolder(), gun, player, what, Integer.class, value);
    }

    Rounds loaded() {
        return gun.getOrDefault(ApocGuns.LOADED, Rounds.NONE);
    }

    int count() {
        return item.getCurrentAmmoCount(gun);
    }

    void leave() {
        bullets.forEach(b -> b.discard());
        h.succeed();
    }
}
