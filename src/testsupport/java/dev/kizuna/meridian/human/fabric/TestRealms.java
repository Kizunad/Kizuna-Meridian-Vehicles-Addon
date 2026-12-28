package dev.kizuna.meridian.human.fabric;

import dev.kizuna.meridian.protocol.pb.ActivityMessages.BodyActivity;
import dev.kizuna.meridian.protocol.pb.BodyMessages.Realm;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.TechniqueHostRequest;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** 测试和实拍用：把一个玩家升到某个境界，逐级提交真实的身体活动。放在这个包里才够得着玩家身体。 */
public final class TestRealms {
    private TestRealms() { }

    public static void raise(ServerPlayer player, Realm target) {
        HumanPlayerBody body = HumanTechniqueHost.state().find(player.getUUID());
        int now = Realm.valueOf(body.snapshot().realm().name()).getNumber();
        for (int number = now + 1; number <= target.getNumber(); number++) {
            submit(body, BodyActivity.newBuilder().setRealm(Realm.forNumber(number)).build());
        }
    }

    private static void submit(HumanPlayerBody body, BodyActivity activity) {
        long now = HumanTechniqueHost.nowMillis();
        body.settle(now);
        var response = body.applyTechnique(now, TechniqueHostRequest.newBuilder()
                .setRequestId(UUID.randomUUID().toString())
                .setExpectedRevision(body.snapshot().revision())
                .setActivity(activity).build());
        if (response.hasFailure()) {
            throw new IllegalStateException("升境界被拒：" + response.getFailure());
        }
    }
}
