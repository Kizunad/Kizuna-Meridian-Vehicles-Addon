package dev.kizuna.meridian.vehicles.client;

import dev.kizuna.meridian.vehicles.Carried;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.renderer.entity.EntityRenderers;

/** 登记车船的画法和按键。 */
public final class VehiclesClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        for (String id : List.of("raft", "fishing_boat", "bed_crossbow")) {
            EntityRenderers.register(VehiclesMod.rig(id), context -> new RigRenderer(context, id));
        }
        EntityRenderers.register(VehiclesMod.boltType(), HeavyBoltRenderer::new);
        ClientTickEvents.END_CLIENT_TICK.register(CrewControls::tick);
        ClientTickEvents.END_LEVEL_TICK.register(level -> Carried.smooth());
    }
}
