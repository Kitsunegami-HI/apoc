package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.recruit.Hires;
import io.netty.handler.codec.DecoderException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** A private supplement to the owner's hub. No scores, places or memories in the squad view or entity data. */
public record BondReport(Map<UUID, Bond> entries) implements CustomPacketPayload {
    public static final Type<BondReport> TYPE = new Type<>(ApocCompanion.id("bond_book"));
    public static final StreamCodec<FriendlyByteBuf, BondReport> CODEC = StreamCodec.of(BondReport::write, BondReport::read);

    public BondReport { entries = Map.copyOf(entries); }

    @Override
    public Type<BondReport> type() { return TYPE; }

    public static BondReport of(ServerPlayer owner) {
        Hires hires = Hires.of(owner.server);
        Map<UUID, Bond> entries = new HashMap<>();
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            if (entries.size() >= HubView.MOST) break;
            if (hires.of(id).filter(h -> dev.apoc.companion.character.Reserves.is(h.who())).isPresent()) continue;
            entries.put(id, hires.bond(owner.getUUID(), id));
        }
        return new BondReport(entries);
    }

    private static void write(FriendlyByteBuf buf, BondReport report) {
        buf.writeVarInt(report.entries.size());
        report.entries.forEach((id, bond) -> {
            buf.writeUUID(id);
            buf.writeByte(bond.affection());
            buf.writeByte(bond.trust());
            buf.writeByte(bond.feeling());
            buf.writeVarLong(bond.changed());
            buf.writeVarInt(bond.memories().size());
            for (Bond.Memory m : bond.recent()) {
                buf.writeEnum(m.event());
                buf.writeVarLong(m.first());
                buf.writeVarLong(m.last());
                buf.writeVarInt(m.times());
                buf.writeResourceLocation(m.dimension());
                buf.writeBlockPos(m.place());
            }
        });
    }

    private static BondReport read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > HubView.MOST) throw new DecoderException("Invalid hire count");
        Map<UUID, Bond> entries = new HashMap<>();
        for (int i = 0; i < count; i++) {
            UUID id = buf.readUUID();
            int affection = buf.readByte(), trust = buf.readByte(), feeling = buf.readByte();
            long changed = buf.readVarLong();
            int size = buf.readVarInt();
            if (size < 0 || size > Bond.Event.values().length) throw new DecoderException("Invalid memory count");
            var memories = new EnumMap<Bond.Event, Bond.Memory>(Bond.Event.class);
            for (int k = 0; k < size; k++) {
                Bond.Event event = buf.readEnum(Bond.Event.class);
                memories.put(event, new Bond.Memory(event, buf.readVarLong(), buf.readVarLong(), buf.readVarInt(),
                        buf.readResourceLocation(), buf.readBlockPos()));
            }
            entries.put(id, new Bond(affection, trust, feeling, changed, memories));
        }
        return new BondReport(entries);
    }
}
