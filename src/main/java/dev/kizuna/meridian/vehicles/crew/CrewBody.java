package dev.kizuna.meridian.vehicles.crew;

import dev.kizuna.meridian.core.Anatomy;
import dev.kizuna.meridian.core.BodySnapshot;
import dev.kizuna.meridian.core.TissueCapabilities;
import dev.kizuna.meridian.human.server.HumanStamina;
import dev.kizuna.meridian.protocol.ActivityHostProtobuf;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.HealthHostProtobuf;
import dev.kizuna.meridian.protocol.MeridianProtocol;
import dev.kizuna.meridian.protocol.pb.ActivityHostMessages.ActivityHostRequest;
import dev.kizuna.meridian.protocol.pb.ActivityMessages.BodyActivity;
import dev.kizuna.meridian.protocol.pb.BodyMessages;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostResponse;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.BodyCommand;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.RequestEnvelope;
import dev.kizuna.meridian.server.BodyActivityHost;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;

/** 读操作的人眼下有多大力气，把使的力记成他身上的疲劳。 */
public final class CrewBody {
    private static final String CALLER = "meridian_vehicles:work";
    private static final Set<String> LEFT_ARM = Set.of("left_upper_arm", "left_forearm", "left_hand");
    private static final Set<String> RIGHT_ARM = Set.of("right_upper_arm", "right_forearm", "right_hand");
    private static final Set<String> BACK = Set.of("chest", "abdomen", "pelvis");
    /** 体力剩不到这么多就算累坏了。 */
    private static final double TIRED = 0.05;

    private CrewBody() { }

    /** 某几个部位的肌肉加起来的力量：寻常多少，眼下多少。 */
    private static final class Strength {
        private double base;
        private double now;

        private void add(double ordinary, double available) {
            base += ordinary;
            now += available;
        }

        private double ratio() {
            return base > 0 ? now / base : 0;
        }
    }

    /** 没有人体的生物按寻常身体算。 */
    public static Effort read(LivingEntity crew) {
        Optional<BodyMessages.BodySnapshot> message = VanillaDamageFabric.inspectBody(crew);
        if (message.isEmpty()) {
            return Effort.ORDINARY;
        }
        BodySnapshot body = BodyProtobuf.fromMessage(message.get());
        var left = new Strength();
        var right = new Strength();
        var back = new Strength();
        for (Anatomy.TissueDefinition tissue : body.structure().tissues()) {
            Strength group = group(tissue.partId().value(), left, right, back);
            double ordinary = tissue.capacity().strengthNewtons();
            if (group != null && ordinary > 0) {
                group.add(ordinary, TissueCapabilities.available(body, tissue.id()).strengthNewtons());
            }
        }
        if (left.base <= 0 && right.base <= 0) {
            return Effort.ORDINARY;
        }
        boolean tired = HumanStamina.from(body).remainingRatio() < TIRED;
        return Effort.of(left.ratio(), right.ratio(), back.ratio(), tired);
    }

    private static Strength group(String part, Strength left, Strength right, Strength back) {
        if (LEFT_ARM.contains(part)) {
            return left;
        }
        if (RIGHT_ARM.contains(part)) {
            return right;
        }
        return BACK.contains(part) ? back : null;
    }

    /** 使掉全身体力的 share 份；剩得不够就有多少使多少。 */
    public static void tire(LivingEntity crew, double share) {
        Optional<BodyMessages.BodySnapshot> message = VanillaDamageFabric.inspectBody(crew);
        if (message.isEmpty()) {
            return;
        }
        HumanStamina stamina = HumanStamina.from(BodyProtobuf.fromMessage(message.get()));
        double joules = Math.min(stamina.capacityJoules() * share, stamina.availableJoules());
        if (joules <= 0) {
            return;
        }
        BodyActivity activity = BodyActivity.newBuilder().addAllTissueFatigue(stamina.cost(joules)).build();
        commit(crew, message.get(), activity);
    }

    private static void commit(LivingEntity crew, BodyMessages.BodySnapshot body, BodyActivity activity) {
        BodyCommand command = BodyCommand.newBuilder()
                .setBodyId(body.getId())
                .setExpectedRevision(body.getRevision())
                .setExecuteActivity(activity)
                .build();
        RequestEnvelope envelope = RequestEnvelope.newBuilder()
                .setProtocolVersion(MeridianProtocol.VERSION)
                .setRequestId(UUID.randomUUID().toString())
                .setBodyCommand(command)
                .build();
        ActivityHostRequest request = ActivityHostRequest.newBuilder()
                .setProtocolVersion(MeridianProtocol.VERSION)
                .setRequestId(envelope.getRequestId())
                .setSubjectId(crew.getStringUUID())
                .setActivity(envelope)
                .build();
        byte[] payload = ActivityHostProtobuf.encodeRequest(request);
        var hosts = FabricLoader.getInstance().getEntrypoints("meridian_activity_host", BodyActivityHost.class);
        for (BodyActivityHost host : hosts) {
            HealthHostResponse response = HealthHostProtobuf.decodeResponse(host.exchange(CALLER, payload));
            // 身体在这一刻正好被别处改过时宿主会退回，这一下就不记疲劳。
            if (response.hasBody() || response.hasFailure()) {
                return;
            }
        }
    }
}
