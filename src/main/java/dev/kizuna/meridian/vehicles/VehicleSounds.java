package dev.kizuna.meridian.vehicles;

import java.util.Map;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 每件事响哪一声。 */
public final class VehicleSounds {
    private record Sound(SoundEvent event, float volume, float pitch) { }

    private static final float SWAY = 0.12F;
    private static final Map<String, Sound> SOUNDS = Map.ofEntries(
            Map.entry("raft.pole_in", new Sound(SoundEvents.PLAYER_SPLASH, 0.25F, 0.8F)),
            Map.entry("raft.pole_out", new Sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.6F, 0.7F)),
            Map.entry("boat.oar_in", new Sound(SoundEvents.BOAT_PADDLE_WATER, 0.7F, 0.95F)),
            Map.entry("boat.oar_out", new Sound(SoundEvents.GENERIC_SWIM, 0.25F, 1.4F)),
            Map.entry("boat.bump", new Sound(SoundEvents.WOOD_HIT, 1, 0.6F)),
            Map.entry("boat.aground", new Sound(SoundEvents.GRAVEL_STEP, 1, 0.6F)),
            Map.entry("chest.stow", new Sound(SoundEvents.WOOD_PLACE, 0.8F, 0.8F)),
            Map.entry("crossbow.crank", new Sound(SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.8F, 0.6F)),
            Map.entry("crossbow.full", new Sound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.6F, 1.3F)),
            Map.entry("crossbow.load", new Sound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.7F, 1.2F)),
            Map.entry("crossbow.fire", new Sound(SoundEvents.CROSSBOW_SHOOT, 1.6F, 0.5F)),
            Map.entry("crossbow.empty", new Sound(SoundEvents.DISPENSER_FAIL, 0.6F, 0.8F)),
            Map.entry("bolt.hit_wood", new Sound(SoundEvents.TRIDENT_HIT_GROUND, 1.2F, 0.7F)),
            Map.entry("bolt.hit_stone", new Sound(SoundEvents.ANVIL_LAND, 0.3F, 1.6F)),
            Map.entry("bolt.hit_flesh", new Sound(SoundEvents.TRIDENT_HIT, 1.1F, 0.7F)),
            Map.entry("bolt.hit_shield", new Sound(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 0.8F, 0.8F)));

    private VehicleSounds() { }

    /** 只在服务端响，周围的人都听得到。 */
    public static void play(Level level, Vec3 at, String name) {
        Sound sound = SOUNDS.get(name);
        if (sound == null) {
            throw new IllegalArgumentException("没有这个声音 " + name);
        }
        float pitch = sound.pitch() * (1 + SWAY * (level.getRandom().nextFloat() - 0.5F));
        level.playSound(null, at.x, at.y, at.z, sound.event(), SoundSource.NEUTRAL, sound.volume(), pitch);
    }
}
