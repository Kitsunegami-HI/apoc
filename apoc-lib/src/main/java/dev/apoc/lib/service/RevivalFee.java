package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.server.level.ServerPlayer;

/**
 * The revival fee (design doc: trade, the revival fee; companions, 倒下、待救和复活): what a player pays to have someone
 * revived aboard, a set sum by how far the infirmary's people trust him. One schedule for all: a companion of his who
 * counted as dead, and (when it comes) himself. Provided by apoc-trade, which keeps trust. Without it there is no fee: 0.
 * Server side. Lib 1.27.0.
 */
public interface RevivalFee {
    /** What {@code payer} pays for one revival now, in the currency's smallest unit; 0 for nothing. */
    long fee(ServerPlayer payer);

    RevivalFee ABSENT = payer -> 0;
    ServiceKey<RevivalFee> KEY = new ServiceKey<>(ApocLib.id("revival_fee"), RevivalFee.class, ABSENT);

    static RevivalFee get() {
        return ApocServices.get(KEY);
    }
}
