package dev.apoc.facility;

import dev.apoc.facility.security.AccessCredential;
import dev.apoc.facility.security.FacilityKeyItem;
import dev.apoc.facility.security.FacilityKeycardItem;
import dev.apoc.facility.site.Site;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Keys, keycards, and the {@code apoc_facility:access_credential} item component. */
public final class FacilityItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);

    public static final Supplier<DataComponentType<AccessCredential>> ACCESS_CREDENTIAL =
            COMPONENTS.registerComponentType("access_credential",
                    b -> b.persistent(AccessCredential.CODEC).networkSynchronized(AccessCredential.STREAM_CODEC));

    // Physical keys (durable, consumed per unlock)
    public static final DeferredItem<FacilityKeyItem> STOREROOM_KEY = ITEMS.register("storeroom_key",
            () -> new FacilityKeyItem(new Item.Properties().durability(5).setNoRepair(),
                    AccessCredential.ofCategories(ApocFacility.id("military_storage"))));
    public static final DeferredItem<FacilityKeyItem> ARMORY_KEY = ITEMS.register("armory_key",
            () -> new FacilityKeyItem(new Item.Properties().durability(3).setNoRepair(),
                    AccessCredential.ofCategories(ApocFacility.id("military_armory"))));

    // Electronic keycards (unlimited uses)
    public static final DeferredItem<FacilityKeycardItem> MILITARY_GREEN_KEYCARD = ITEMS.register("military_green_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("military_common"))));
    public static final DeferredItem<FacilityKeycardItem> BASE_BLUE_KEYCARD = ITEMS.register("base_blue_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("modern_base"))));
    public static final DeferredItem<FacilityKeycardItem> BUNKER_RED_KEYCARD = ITEMS.register("bunker_red_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("bunker_core"))));
    public static final DeferredItem<FacilityKeycardItem> CONTAINMENT_PURPLE_KEYCARD = ITEMS.register("containment_purple_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("magitech_containment"))));
    public static final DeferredItem<FacilityKeycardItem> HOSPITAL_YELLOW_KEYCARD = ITEMS.register("hospital_yellow_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("military_hospital"))));
    public static final DeferredItem<FacilityKeycardItem> UNDERGROUND_BLACK_KEYCARD = ITEMS.register("underground_black_keycard",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("underground_core"))));

    // Cross-facility industrial / port passes (blue -> purple -> gold; reusable across ports & future factories)
    public static final DeferredItem<FacilityKeycardItem> INDUSTRIAL_WORKER_CARD = ITEMS.register("industrial_worker_card",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("industrial_ops"))));
    public static final DeferredItem<FacilityKeycardItem> INDUSTRIAL_CUSTOMS_CARD = ITEMS.register("industrial_customs_card",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("industrial_customs"))));
    public static final DeferredItem<FacilityKeycardItem> INDUSTRIAL_MASTER_CARD = ITEMS.register("industrial_master_card",
            () -> new FacilityKeycardItem(new Item.Properties().stacksTo(1),
                    AccessCredential.ofCategories(ApocFacility.id("industrial_director"))));

    /** The ticket to the underground facility. It opens no lock; the facility's entrance, once there is one, will take it. */
    public static final DeferredItem<Item> UNDERGROUND_WHITE_KEYCARD = ITEMS.register("underground_white_keycard",
            () -> new Item(new Item.Properties().stacksTo(1)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("apoc_facility.tooltip.keycard_single_use"));
                }
            });

    private FacilityItems() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
    }

    public static AccessCredential credentialOf(ItemStack stack) {
        AccessCredential explicit = stack.get(ACCESS_CREDENTIAL.get());
        if (explicit != null) return explicit;
        if (stack.getItem() instanceof FacilityKeyItem key) return key.defaultCredential();
        if (stack.getItem() instanceof FacilityKeycardItem card) return card.defaultCredential();
        return AccessCredential.EMPTY;
    }

    public static void setCredential(ItemStack stack, Optional<ResourceLocation> facilityId, List<ResourceLocation> categories) {
        stack.set(ACCESS_CREDENTIAL.get(), AccessCredential.of(facilityId, categories));
    }

    public static void appendCredentialTooltip(ItemStack stack, List<Component> tooltip) {
        AccessCredential cred = credentialOf(stack);
        // A building's own key says in its name all there is to say.
        if (cred.facilityId().filter(Site::isId).isPresent()) return;
        if (cred.facilityId().isPresent()) {
            tooltip.add(Component.translatable("apoc_facility.tooltip.facility_id", cred.facilityId().get().toString()));
        }
        if (!cred.categories().isEmpty()) {
            String joined = String.join(", ", cred.categories().stream().map(ResourceLocation::toString).toList());
            tooltip.add(Component.translatable("apoc_facility.tooltip.categories", joined));
        }
    }
}
