package dev.apoc.trade.client;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.CommissionItem;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/** What a {@link CommissionItem} looks like: the item its {@code look} names, or its own picture, paper, where there is no such item. */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
final class CommissionLook extends ItemOverrides {
    @SubscribeEvent
    static void onBaked(ModelEvent.ModifyBakingResult event) {
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(CommissionItem.ITEM.getId()), (id, own) -> new BakedModelWrapper<>(own) {
            private final ItemOverrides look = new CommissionLook();

            @Override
            public ItemOverrides getOverrides() {
                return look;
            }
        });
    }

    @Override
    public @Nullable BakedModel resolve(BakedModel own, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
        CommissionItem.Thing thing = stack.get(CommissionItem.THING.get());
        Item item = thing == null ? Items.AIR : BuiltInRegistries.ITEM.get(thing.look());
        if (item == Items.AIR || item == CommissionItem.ITEM.get()) return own;
        BakedModel look = Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item);
        // One drawn by code of its own (a shield, a gun) is drawn by asking the item, and this is another.
        return look == null || look.isCustomRenderer() ? own : look;
    }
}
