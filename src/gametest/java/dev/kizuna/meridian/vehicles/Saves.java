package dev.kizuna.meridian.vehicles;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

/** 把一件车船存成标签再读成新的一件。 */
final class Saves {
    private Saves() { }

    @SuppressWarnings("unchecked")
    static <T extends Rig> T reload(GameTestHelper test, T rig, String name) {
        var level = test.getLevel();
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        rig.saveWithoutId(output);
        T copy = (T) VehiclesMod.rig(name).create(level, EntitySpawnReason.LOAD);
        copy.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
        return copy;
    }
}
