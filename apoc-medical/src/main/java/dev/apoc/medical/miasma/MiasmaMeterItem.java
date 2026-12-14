package dev.apoc.medical.miasma;

import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.scan.ScannerItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The miasma meter: used as the health scanner is, on a player in reach or on oneself, it tells only how foul the air
 * is where they are, whatever they wear, and the dose of miasma they have breathed, in the chat. Not used up.
 */
public final class MiasmaMeterItem extends ScannerItem {
    private static final int SECONDS = 2;

    public MiasmaMeterItem(Properties properties) {
        super(properties);
    }

    @Override
    protected void found(ServerPlayer user, ServerPlayer patient) {
        user.sendSystemMessage(reading(user, patient));
    }

    @Override
    public String usingKey() {
        return "apoc_medical.hud.metering";
    }

    @Override
    protected int seconds() {
        return SECONDS;
    }

    /** What it reads on {@code patient}, as {@code user} is told it. */
    public static Component reading(ServerPlayer user, ServerPlayer patient) {
        int air = Math.round(Miasma.air(patient)), dose = Math.round(Miasma.dose(Bodies.of(patient)));
        return patient == user ? Component.translatable("apoc_medical.miasma_meter.self", air, dose)
                : Component.translatable("apoc_medical.miasma_meter.other", patient.getDisplayName(), air, dose);
    }
}
