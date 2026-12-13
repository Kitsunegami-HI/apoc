package dev.apoc.medical.temperature;

import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.scan.ScannerItem;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The thermometer: used as the health scanner is, on a player in reach or on oneself, it tells only the core temperature
 * and how warm it feels to them, in the chat. Cheap, and not used up.
 */
public final class ThermometerItem extends ScannerItem {
    private static final int SECONDS = 2;

    public ThermometerItem(Properties properties) {
        super(properties);
    }

    @Override
    protected void found(ServerPlayer user, ServerPlayer patient) {
        user.sendSystemMessage(reading(user, patient));
    }

    @Override
    public String usingKey() {
        return "apoc_medical.hud.measuring";
    }

    @Override
    protected int seconds() {
        return SECONDS;
    }

    /** What it reads on {@code patient}, as {@code user} is told it. */
    public static Component reading(ServerPlayer user, ServerPlayer patient) {
        Body body = Bodies.of(patient);
        String core = String.format(Locale.ROOT, "%.1f", body.core());
        String felt = String.valueOf(Math.round(Temperature.felt(patient, body).total()));
        return patient == user ? Component.translatable("apoc_medical.thermometer.self", core, felt)
                : Component.translatable("apoc_medical.thermometer.other", patient.getDisplayName(), core, felt);
    }
}
