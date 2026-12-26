package dev.kizuna.meridian.vehicles.client;

import dev.kizuna.meridian.vehicles.CrewOrders;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** 就位以后把两个鼠标键的按放报给服务端；坐船时视线跟着船头转。 */
public final class CrewControls {
    private static CrewOrder sent = CrewOrder.NONE;
    /** 上次报过以后点过的键；点得再快也不漏。 */
    private static CrewOrder tapped = CrewOrder.NONE;

    private CrewControls() { }

    public static void tapAttack() {
        tapped = tapped.or(new CrewOrder(true, false));
    }

    public static void tapUse() {
        tapped = tapped.or(new CrewOrder(false, true));
    }

    static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        CrewOrder taps = tapped;
        tapped = CrewOrder.NONE;
        if (player == null) {
            sent = CrewOrder.NONE;
            return;
        }
        if (player.getVehicle() instanceof Watercraft craft) {
            float turned = Mth.wrapDegrees(craft.getYRot() - craft.yRotO);
            player.setYRot(player.getYRot() + turned);
            player.setYHeadRot(player.getYHeadRot() + turned);
        }
        if (!CrewOrders.busy(player)) {
            sent = CrewOrder.NONE;
            return;
        }
        boolean free = client.gui.screen() == null;
        CrewOrder order = taps;
        if (free) {
            order = order.or(new CrewOrder(client.options.keyAttack.isDown(), client.options.keyUse.isDown()));
        }
        if (!order.equals(sent)) {
            sent = order;
            ClientPlayNetworking.send(order);
        }
    }
}
