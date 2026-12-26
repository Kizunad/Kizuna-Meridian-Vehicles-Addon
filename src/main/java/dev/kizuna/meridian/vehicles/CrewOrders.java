package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.technique.fabric.TechniqueFabric;
import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import dev.kizuna.meridian.vehicles.crew.Seat;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;

/** 就位的人按着哪些键；手占着的时候不能打人、用东西、起功法。 */
public final class CrewOrders {
    private static final Map<UUID, Keys> ORDERS = new HashMap<>();
    private static MinecraftServer server;

    /**
     * held 是眼下按着的；fresh 是这一刻开始以后按过的，下一刻一开始挪进 tapped，管满那一整刻。
     * 按下和松开挤在一起也算按了一下，不管报到时车船这一刻动没动过。
     */
    private record Keys(CrewOrder held, CrewOrder tapped, CrewOrder fresh) {
        private static final Keys NONE = new Keys(CrewOrder.NONE, CrewOrder.NONE, CrewOrder.NONE);

        private Keys report(CrewOrder order) {
            return new Keys(order, tapped, fresh.or(order));
        }

        private Keys nextTick() {
            return new Keys(held, fresh, CrewOrder.NONE);
        }
    }

    private CrewOrders() { }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(CrewOrder.TYPE, CrewOrder.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CrewOrder.TYPE,
                (order, context) -> receive(context.player(), order));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, ending) -> forget(handler.player));
        ServerTickEvents.START_SERVER_TICK.register(starting ->
                ORDERS.replaceAll((player, keys) -> keys.nextTick()));
        ServerLifecycleEvents.SERVER_STARTED.register(started -> server = started);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            server = null;
            ORDERS.clear();
        });
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> gate(player));
        UseItemCallback.EVENT.register((player, level, hand) -> gate(player));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> gate(player));
        TechniqueFabric.SERVICE_STARTED.register(service -> service.addCastCheck((caster, request) -> {
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(caster);
            return player != null && busy(player) ? Optional.of("手上正忙着") : Optional.empty();
        }));
    }

    /** 收下就位的人报来的按键；没就位的不理。 */
    public static void receive(ServerPlayer player, CrewOrder order) {
        if (busy(player)) {
            ORDERS.put(player.getUUID(), ORDERS.getOrDefault(player.getUUID(), Keys.NONE).report(order));
        }
    }

    static CrewOrder of(ServerPlayer player) {
        Keys keys = ORDERS.getOrDefault(player.getUUID(), Keys.NONE);
        return keys.held().or(keys.tapped());
    }

    static void forget(ServerPlayer player) {
        ORDERS.remove(player.getUUID());
    }

    /** 手被车船占着。 */
    public static boolean busy(Entity entity) {
        return entity.getVehicle() instanceof Rig rig
                && rig.seatOf(entity).map(Seat::duty).filter(Seat.Duty::busy).isPresent();
    }

    private static InteractionResult gate(Entity player) {
        return busy(player) ? InteractionResult.FAIL : InteractionResult.PASS;
    }
}
