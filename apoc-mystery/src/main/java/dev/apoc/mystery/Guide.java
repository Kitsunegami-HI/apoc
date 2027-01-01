package dev.apoc.mystery;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.mystery.client.GuideScreen;
import io.netty.buffer.ByteBuf;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The paper contains no knowledge. Read only the visitor's own record in this instance. */
public final class Guide extends Item {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Mystery.ID);
    public static final Supplier<Item> PAPER = ITEMS.register("guide", Guide::new);

    private Guide() { super(new Item.Properties().stacksTo(1)); }

    static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener(Guide::packets);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) Night.clock(p).ifPresent(marker -> {
            if (!PlayerActionEvent.allowed(p,Mystery.id("guide"))) return;
            CompoundTag state=marker.getPersistentData();
            long elapsed=level.getGameTime()-state.getLong("Start");
            if (state.contains(p.getStringUUID()) && elapsed>=0 && elapsed<Passage.LIMIT) {
                show(p,marker.blockPosition().offset(-72,-17,-71),state.getCompound(p.getStringUUID()),elapsed,true);
            }
        });
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    public record Sheet(boolean open, CompoundTag data) implements CustomPacketPayload {
        static final Type<Sheet> TYPE = new Type<>(Mystery.id("sheet"));
        static final StreamCodec<ByteBuf,Sheet> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Sheet::open, ByteBufCodecs.COMPOUND_TAG, Sheet::data, Sheet::new);
        @Override public Type<Sheet> type() { return TYPE; }
    }

    private static void packets(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1");
        r.playToClient(Sheet.TYPE, Sheet.CODEC, (s,c) -> c.enqueueWork(() -> GuideScreen.receive(s)));
    }

    private static void show(ServerPlayer p, BlockPos base, CompoundTag one, long elapsed, boolean open) {
        if (p.connection==null || !p.connection.hasChannel(Sheet.TYPE)) return;
        CompoundTag data=new CompoundTag();
        data.putInt("Names",one.getInt("Names") | Landmark.INITIAL);
        data.putInt("Notes",one.getInt("Notes"));
        data.putInt("Act",Passage.act(elapsed));
        data.putLong("Origin",base.asLong());
        PacketDistributor.sendToPlayer(p,new Sheet(open,data));
    }

    static void visit(ServerLevel level, BlockPos base, ServerPlayer p, CompoundTag group, CompoundTag one,
                      BlockPos pos, Passage.Place place, long elapsed) {
        if (!one.getBoolean("Paper") && (p.getInventory().contains(new ItemStack(PAPER.get()))
                || (p.getInventory().getFreeSlot()>=0 && p.addItem(new ItemStack(PAPER.get()))))) {
            one.putBoolean("Paper",true);
            p.sendSystemMessage(Component.translatable("apoc_mystery.guide.welcome"));
        }
        int x=pos.getX(), y=pos.getY(), z=pos.getZ();
        int names = one.getInt("Names") | Landmark.INITIAL;
        int notes = one.getInt("Notes");
        for (Landmark l : Landmark.values()) {
            int stage = l.visit(x,y,z,place);
            if (stage >= 1) names |= l.bit();
            if (l.clue == place) {
                names |= l.bit();
                notes |= l.bit();
            }
        }
        if (place == Passage.Place.BRIDGE) names |= Landmark.DYE.bit();
        if (place == Passage.Place.BOAT) names |= Landmark.SHEN.bit();
        if (place == Passage.Place.TEA) names |= Landmark.TEMPLE.bit();
        if (y >= 17 && y <= 20 && Math.abs(x-72)<=3 && z>=12 && z<=18
                && level.isEmptyBlock(base.offset(72,18,15))) {
            names |= Landmark.IMAGE.bit();
        }
        if (Passage.act(elapsed) >= 2 && !group.getBoolean("GuestDoor")
                && Math.abs(x-121)<=2 && z>=62 && z<=64 && y>=17 && y<=19) {
            BlockPos sill=base.offset(121,17,61);
            if (level.getBlockState(sill).is(Blocks.CHISELED_STONE_BRICKS)
                    && level.getBlockState(sill.above()).is(Blocks.CHISELED_STONE_BRICKS)) {
                level.removeBlock(sill,false);
                level.removeBlock(sill.above(),false);
                level.playSound(null,sill,SoundEvents.WOODEN_DOOR_OPEN,SoundSource.AMBIENT,1,.55f);
            }
            group.putBoolean("GuestDoor",true);
        }
        one.putInt("Names",names);
        one.putInt("Notes",notes);
        // No private data on the stack and no edits sent by clients. Refresh after reconnecting, too.
        if (p.isHolding(PAPER.get())) {
            if (!one.getBoolean("Held") || elapsed-one.getLong("Read")>=20
                    || one.getInt("Shown")!=names) {
                show(p,base,one,elapsed,false);
                one.putLong("Read",elapsed);
                one.putInt("Shown",names);
            }
            one.putBoolean("Held",true);
        } else one.remove("Held");
    }

    static void talk(ServerPlayer p, int role) {
        Night.clock(p).ifPresent(m -> {
            CompoundTag one=m.getPersistentData().getCompound(p.getStringUUID());
            Landmark l = switch (role) {
                case 0 -> Landmark.DYE;
                case 1 -> Landmark.SHEN;
                default -> Landmark.TEMPLE;
            };
            one.putInt("Names",one.getInt("Names") | l.bit());
        });
    }

}
