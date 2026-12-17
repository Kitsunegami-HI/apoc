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
import com.tacz.guns.network.message.event.ServerMessageGunDraw;
import com.tacz.guns.network.message.event.ServerMessageGunFinishReload;
import com.tacz.guns.network.message.event.ServerMessageGunFire;
import com.tacz.guns.network.message.event.ServerMessageGunFirePost;
import com.tacz.guns.network.message.event.ServerMessageGunFireSelect;
import com.tacz.guns.network.message.event.ServerMessageGunMelee;
import com.tacz.guns.network.message.event.ServerMessageGunReload;
import com.tacz.guns.network.message.event.ServerMessageGunShoot;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.manager.CommonDataManager;
import com.tacz.guns.resource.network.DataType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.GunAmmoUnloadHelper;
import java.lang.reflect.Method;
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
 * out if it is not there; one adds a method TaCZ's ammo box does not have, and is left out if it has one; two have the
 * messages TaCZ sends of a gun keep a copy of it, and are left out if a message has not the constructor or the field. Those
 * left out, a client could be sent a gun while this mod changes it, and be thrown out of the game. A mixin may be
 * left out otherwise too: another mod's may be at odds with it. So the methods must be there, and each mixin must have gone
 * in, which is told by a method of it in TaCZ's class that says it is from there ({@link MixinMerged}); the ammo box's
 * method must be that one. One left out, guns are as TaCZ has them, with a line in the log. The client's own mixin is
 * checked by the client, and turns off only what it does ({@link #client}).
 */
public final class Tacz {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String MIXINS = "dev.apoc.guns.mixin.";
    private static volatile boolean known;

    private Tacz() {}

    /** Whether special rounds, magazines and calibres do anything. */
    public static boolean known() {
        return known;
    }

    public static void start() {
        try {
            check(mixins());
            GunEvents.listen();
            known = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            unknown(e);
        }
    }

    /** This mod's mixins into TaCZ, by the class each goes into; but the client's own, which the client checks ({@link #client}). */
    public static Map<Class<?>, String> mixins() {
        return Map.ofEntries(Map.entry(AbstractGunItem.class, "AbstractGunItemMixin"), Map.entry(AmmoBoxItem.class, "AmmoBoxItemMixin"),
                Map.entry(AmmoItem.class, "AmmoItemMixin"), Map.entry(AmmoStorageBlockEntity.class, "AmmoStorageBlockEntityMixin"),
                Map.entry(AmmoStorageBlock.class, "AmmoStorageBlockMixin"), Map.entry(AttachmentDataUtils.class, "AttachmentDataUtilsMixin"),
                Map.entry(CommonDataManager.class, "CommonDataManagerMixin"), Map.entry(GunAmmoUnloadHelper.class, "GunAmmoUnloadHelperMixin"),
                Map.entry(ModernKineticGunItem.class, "ModernKineticGunItemMixin"), Map.entry(ServerMessageGunDraw.class, "GunDrawMessageMixin"),
                Map.entry(ServerMessageGunFinishReload.class, "GunMessageMixin"), Map.entry(ServerMessageGunFire.class, "GunMessageMixin"),
                Map.entry(ServerMessageGunFirePost.class, "GunMessageMixin"), Map.entry(ServerMessageGunFireSelect.class, "GunMessageMixin"),
                Map.entry(ServerMessageGunMelee.class, "GunMessageMixin"), Map.entry(ServerMessageGunReload.class, "GunMessageMixin"),
                Map.entry(ServerMessageGunShoot.class, "GunMessageMixin"));
    }

    /** Throws if this TaCZ has not all that this mod goes round, or one of {@code mixins} did not go into it. */
    static void check(Map<Class<?>, String> mixins) throws ReflectiveOperationException {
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
        if (!ours(AmmoBoxItem.class.getDeclaredMethod("verifyComponentsAfterLoad", ItemStack.class), "AmmoBoxItemMixin")) {
            throw new NoSuchMethodException("AmmoBoxItem.verifyComponentsAfterLoad is not AmmoBoxItemMixin's");
        }
        AmmoStorageBlock.class.getDeclaredMethod("fillAmmoBox", AmmoStorageBlockEntity.class, ItemStack.class, IAmmoBox.class, Player.class);
        AmmoStorageBlockEntity.class.getDeclaredMethod("extractAmmo", ResourceLocation.class, int.class, boolean.class);
        for (Map.Entry<Class<?>, String> mixin : mixins.entrySet()) wentIn(mixin.getKey(), mixin.getValue());
    }

    /** A method of TaCZ's, found: one the client's own mixin goes round ({@link #client}). */
    @FunctionalInterface
    public interface Target {
        Method method() throws ReflectiveOperationException;
    }

    /**
     * On the client: whether its own mixin, {@code mixin}, went round {@code target}, as the others went round theirs
     * ({@link #start}). {@code target} is found here, so that one this TaCZ has not is told so too. If it did not, what it
     * does is as TaCZ has it, with a line in the log, and nothing else is turned off: on the server the client may be a
     * client of, it is not, and the client would not do as the server does.
     */
    public static boolean client(Target target, String mixin) {
        try {
            wentIn(target.method().getDeclaringClass(), mixin);
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.error("apoc-guns' {} is left out: what it does is as TaCZ has it. {}", MIXINS + mixin, e.toString());
            return false;
        }
    }

    /** That {@code mixin}, of {@code dev.apoc.guns.mixin}, went into {@code target}: a method there is from it. */
    private static void wentIn(Class<?> target, String mixin) throws NoSuchMethodException {
        for (Method method : target.getDeclaredMethods()) {
            if (ours(method, mixin)) return;
        }
        throw new NoSuchMethodException(MIXINS + mixin + " did not go into " + target.getName());
    }

    /** Whether {@code method} is from {@code mixin}, of {@code dev.apoc.guns.mixin}. */
    private static boolean ours(Method method, String mixin) {
        MixinMerged merged = method.getAnnotation(MixinMerged.class);
        return merged != null && merged.mixin().equals(MIXINS + mixin);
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
