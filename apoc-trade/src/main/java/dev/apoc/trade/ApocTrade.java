package dev.apoc.trade;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.commission.CommissionItem;
import dev.apoc.trade.commission.CommissionPoint;
import dev.apoc.trade.commission.When;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.insurance.Insured;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.point.TradeMenus;
import dev.apoc.trade.research.UnlockTypes;
import dev.apoc.trade.senryou.SenryouBlocks;
import dev.apoc.trade.service.Service;
import dev.apoc.trade.trust.TrustCondition;
import dev.apoc.trade.value.Values;
import dev.apoc.trade.wallet.TradeRewards;
import dev.apoc.trade.wallet.TradeWallet;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * apoc-trade (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 *
 * <p>It provides the lib's {@link Wallet}: with apoc-trade installed every price in money ({@code apoc:money}, and the
 * money side of {@code apoc:fallback}) is paid from the player's account. And the lib's {@link ItemValues}, and its
 * {@code RevivalFee} (lib 1.27.0: by trust, {@code revival.RevivalFees}).
 */
@Mod(ApocTrade.MODID)
public final class ApocTrade {
    public static final String MODID = "apoc_trade";

    public ApocTrade(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, TradeConfig.SPEC);
        TradeRewards.register(modBus);
        TradeIcon.register(modBus);
        TradeMenus.register(modBus);
        Merchant.register(modBus);
        SenryouBlocks.register(modBus);
        TrustCondition.register(modBus);
        When.register(modBus);
        CommissionItem.register(modBus);
        CommissionPoint.register(modBus);
        UnlockTypes.register(modBus);
        Service.register(modBus);
        Insured.register(modBus);
        modBus.addListener(TradePayloads::register);
        modBus.addListener((FMLCommonSetupEvent event) -> GunMods.init(FMLEnvironment.dist.isClient()));
        ApocServices.provide(Wallet.KEY, new TradeWallet(), MODID);
        ApocServices.provide(ItemValues.KEY, new Values(), MODID);
        ApocServices.provide(dev.apoc.lib.service.RevivalFee.KEY, dev.apoc.trade.revival.RevivalFees.INSTANCE, MODID);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
