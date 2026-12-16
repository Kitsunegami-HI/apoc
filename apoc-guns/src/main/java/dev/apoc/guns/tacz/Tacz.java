package dev.apoc.guns.tacz;

import com.google.gson.annotations.SerializedName;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.block.AmmoStorageBlock;
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.item.AmmoItem;
import com.tacz.guns.item.ModernKineticGunItem;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.manager.CommonDataManager;
import com.tacz.guns.resource.network.DataType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.GunAmmoUnloadHelper;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * Whether this is a TaCZ this mod knows. Its mixins ({@code dev.apoc.guns.mixin}) each go round a whole method, and are left
 * out if it is not there; one left out, guns are as TaCZ has them, with a line in the log. One adds a method TaCZ's ammo box
 * does not have, and is left out if it has one: that is told by the method not being ours.
 */
public final class Tacz {
    private static final Logger LOG = LogUtils.getLogger();
    private static volatile boolean known;

    private Tacz() {}

    /** Whether special rounds, magazines and calibres do anything. */
    public static boolean known() {
        return known;
    }

    public static void start() {
        try {
            AbstractGunItem.class.getDeclaredMethod("findAndExtractInventoryAmmo", IItemHandler.class, ItemStack.class, int.class);
            AbstractGunItem.class.getDeclaredMethod("dropAllAmmo", Player.class, ItemStack.class);
            AbstractGunItem.class.getDeclaredMethod("canReload", LivingEntity.class, ItemStack.class);
            AbstractGunItem.class.getDeclaredMethod("allowAttachment", ItemStack.class, ItemStack.class);
            AbstractGunItem.class.getDeclaredMethod("allowAttachmentType", ItemStack.class, AttachmentType.class);
            AttachmentDataUtils.class.getDeclaredMethod("getAmmoCountWithAttachment", ItemStack.class, GunData.class);
            GunAmmoUnloadHelper.class.getDeclaredMethod("unloadAmmo", LivingEntity.class, ItemStack.class, AbstractGunItem.class, CommonGunIndex.class, boolean.class, int.class);
            ModernKineticGunItem.class.getDeclaredMethod("modifyProperty", ShooterDataHolder.class, ItemStack.class, LivingEntity.class, String.class, String.class, Class.class, Object.class);
            // Calibres: the guns' data and the list of ammunition as TaCZ loads them, and the "ammo" each gun's data names.
            CommonDataManager.class.getDeclaredMethod("apply", Map.class, ResourceManager.class, ProfilerFiller.class);
            CommonDataManager.class.getDeclaredMethod("getType");
            List.of(DataType.GUN_DATA, DataType.AMMO_INDEX);
            SerializedName ammo = GunData.class.getDeclaredField("ammoId").getAnnotation(SerializedName.class);
            if (ammo == null || !ammo.value().equals("ammo")) throw new NoSuchFieldException("GunData's \"ammo\"");
            // Ammunition and ammo boxes as they are read; what the ammo storage block fills a box with.
            AmmoItem.class.getDeclaredMethod("verifyComponentsAfterLoad", ItemStack.class);
            if (!AmmoBoxItem.class.getDeclaredMethod("verifyComponentsAfterLoad", ItemStack.class).isAnnotationPresent(MixinMerged.class)) {
                throw new NoSuchMethodException("AmmoBoxItem.verifyComponentsAfterLoad is TaCZ's own");
            }
            AmmoStorageBlock.class.getDeclaredMethod("fillAmmoBox", AmmoStorageBlockEntity.class, ItemStack.class, IAmmoBox.class, Player.class);
            AmmoStorageBlockEntity.class.getDeclaredMethod("extractAmmo", ResourceLocation.class, int.class, boolean.class);
            GunEvents.listen();
            known = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            unknown(e);
        }
    }

    /** Listens for {@code type}, until something of TaCZ's turns out to be missing. */
    public static <T extends Event> void listen(EventPriority priority, Class<T> type, Consumer<T> listener) {
        listen(priority, false, type, listener);
    }

    /** @param canceled whether to hear of those that are called off, too */
    public static <T extends Event> void listen(EventPriority priority, boolean canceled, Class<T> type, Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(priority, canceled, type, event -> {
            if (!known) return;
            try {
                listener.accept(event);
            } catch (LinkageError e) {
                unknown(e);
            }
        });
    }

    private static void unknown(Throwable e) {
        known = false;
        LOG.error("apoc-guns does not know this version of TaCZ: its guns are as it has them, without special rounds, magazines and calibres. {}", e.toString());
    }
}
