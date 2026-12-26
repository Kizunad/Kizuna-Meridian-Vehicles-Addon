package dev.kizuna.meridian.vehicles.crew;

import dev.kizuna.meridian.vehicles.VehiclesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 客户端 → 服务端：就位的人两个鼠标键眼下按没按着。走和转向用原版自己报的方向键。 */
public record CrewOrder(boolean attack, boolean use) implements CustomPacketPayload {
    public static final CrewOrder NONE = new CrewOrder(false, false);
    public static final Type<CrewOrder> TYPE = new Type<>(VehiclesMod.id("crew_order"));
    public static final StreamCodec<ByteBuf, CrewOrder> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CrewOrder::attack, ByteBufCodecs.BOOL, CrewOrder::use, CrewOrder::new);

    /** 两份按键合起来。 */
    public CrewOrder or(CrewOrder other) {
        return new CrewOrder(attack || other.attack, use || other.use);
    }

    @Override
    public Type<CrewOrder> type() {
        return TYPE;
    }
}
