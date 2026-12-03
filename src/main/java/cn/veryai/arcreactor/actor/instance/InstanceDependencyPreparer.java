package cn.veryai.arcreactor.actor.instance;

import cn.veryai.arcreactor.actor.instance.model.NetworkRequirement;
import cn.veryai.arcreactor.actor.instance.model.PreparedDependencies;
import cn.veryai.arcreactor.actor.instance.model.PreparedShare;
import cn.veryai.arcreactor.actor.instance.model.ShareRequirement;
import cn.veryai.arcreactor.actor.user.UserResources;
import cn.veryai.arcreactor.actor.user.model.ShareSpec;
import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.UserNetworkState;
import cn.veryai.arcreactor.actor.user.reply.NetworkReply;
import cn.veryai.arcreactor.actor.user.reply.ProjectReply;
import cn.veryai.arcreactor.actor.user.reply.ShareReply;
import cn.veryai.arcreactor.config.InstanceCreationProperties;
import cn.veryai.arcreactor.entity.SysNetworkEntity;
import cn.veryai.arcreactor.enums.SysNetworkType;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.repo.SysNetworkRepo;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Asynchronous workflow dependency preparation; reusable resources remain owned by UserActor. */
@Service
@RequiredArgsConstructor
public class InstanceDependencyPreparer {
    private static final Executor EXECUTOR = task -> Thread.ofVirtual().name("instance-dependencies").start(task);
    private final UserResources userResources;
    private final OpenStackClient openStackClient;
    private final SysNetworkRepo sysNetworkRepo;
    private final InstanceCreationProperties properties;

    public CompletionStage<PreparedDependencies> prepare(String userId, String clusterId,
            ShareSpec shareSpec, NetworkRequirement network) {
        if (shareSpec.kind() != ShareKind.SYSTEM) {
            throw new IllegalArgumentException("Instance dependencies require a system share");
        }
        Duration pollInterval = properties.getDependencyPollInterval();
        requirePositive(pollInterval);
        return CompletableFuture.supplyAsync(() -> {
            try {
                String region = shareSpec.regionId();
                var project = awaitReady(() -> userResources.createProject(userId, clusterId, userId),
                        () -> userResources.getProject(userId, clusterId),
                        reply -> reply.status() == ProjectReply.Status.READY,
                        reply -> reply.status() == ProjectReply.Status.IN_PROGRESS,
                        pollInterval, ErrorCode.INSTANCE_PROJECT_PREPARATION_FAILED);
                if (!userId.equals(project.userId()) || !clusterId.equals(project.clusterId())
                        || !hasText(project.osProjectId())) {
                    throw new BaseException(ErrorCode.INSTANCE_PROJECT_PREPARATION_FAILED);
                }
                String osProjectId = project.osProjectId();
                NetworkRequirement resolved = resolveSharedNetwork(region, network);
                ShareSpec resolvedShare = shareSpec.withOsProjectId(osProjectId);
                var shareReply = awaitReady(() -> userResources.createShare(userId, resolvedShare),
                        () -> userResources.getSystemShare(userId, region),
                        reply -> reply.status() == ShareReply.Status.READY,
                        reply -> reply.status() == ShareReply.Status.IN_PROGRESS,
                        pollInterval, ErrorCode.INSTANCE_SHARE_PREPARATION_FAILED);
                var share = shareReply.share();
                if (!resolvedShare.equals(share.spec())) {
                    throw new BaseException(ErrorCode.INSTANCE_SHARE_PREPARATION_FAILED);
                }
                PreparedShare preparedShare;
                try {
                    preparedShare = PreparedShare.from(userId, share);
                } catch (IllegalArgumentException exception) {
                    throw new BaseException(ErrorCode.INSTANCE_SHARE_PREPARATION_FAILED, exception);
                }
                var networkReply = awaitReady(() -> userResources.createNetwork(userId, clusterId, network.userNetwork()),
                        () -> userResources.getNetwork(userId, region),
                        reply -> reply.status() == NetworkReply.Status.READY,
                        reply -> reply.status() == NetworkReply.Status.IN_PROGRESS,
                        pollInterval, ErrorCode.INSTANCE_USER_NETWORK_PREPARATION_FAILED);
                UserNetworkState readyNetwork = networkReply.network();
                if (!userId.equals(networkReply.userId()) || !region.equals(networkReply.regionId())
                        || !network.userNetwork().equals(readyNetwork.spec()) || !osProjectId.equals(readyNetwork.osProjectId())
                        || !hasText(readyNetwork.osNetworkId()) || !hasText(readyNetwork.osSubnetId())
                        || !hasText(readyNetwork.osRouterId()) || !hasText(readyNetwork.osLocalNetworkId())
                        || !hasText(readyNetwork.osRouterPortId())) {
                    throw new BaseException(ErrorCode.INSTANCE_USER_NETWORK_PREPARATION_FAILED);
                }
                return new PreparedDependencies(osProjectId,
                        new ShareRequirement(userId, share.shareId(), resolvedShare), preparedShare,
                        resolved.withSubNetwork(readyNetwork.osNetworkId(), readyNetwork.osSubnetId(),
                                readyNetwork.osLocalNetworkId()));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new BaseException(ErrorCode.INSTANCE_DEPENDENCY_PREPARATION_INTERRUPTED, exception);
            }
        }, EXECUTOR);
    }

    /** Submit once and poll only while the dependency is in progress. */
    private <T> T awaitReady(Supplier<CompletionStage<T>> create, Supplier<CompletionStage<T>> query,
            Predicate<T> ready, Predicate<T> inProgress,
            Duration pollInterval, ErrorCode failure) throws InterruptedException {
        T reply = awaitReply(create, failure);
        while (reply != null && inProgress.test(reply)) {
            TimeUnit.NANOSECONDS.sleep(pollInterval.toNanos());
            reply = awaitReply(query, failure);
        }
        if (reply == null || !ready.test(reply)) {
            throw new BaseException(failure);
        }
        return reply;
    }

    private <T> T awaitReply(Supplier<CompletionStage<T>> ask, ErrorCode failure)
            throws InterruptedException {
        try {
            return ask.get().toCompletableFuture().get();
        } catch (ExecutionException | RuntimeException exception) {
            Throwable cause = exception;
            while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                    && cause.getCause() != null) {
                cause = cause.getCause();
            }
            throw new BaseException(failure, cause);
        }
    }

    private NetworkRequirement resolveSharedNetwork(String region, NetworkRequirement requested) {
        try {
            List<SysNetworkEntity> matches = sysNetworkRepo.findByRegionId(region).stream()
                    .filter(network -> network.getSysNetworkType() == SysNetworkType.SHARED).toList();
            if (matches.size() != 1) throw new BaseException(ErrorCode.INSTANCE_SHARED_NETWORK_INVALID);
            SysNetworkEntity preset = matches.getFirst();
            if (!preset.isShared() || !hasText(preset.getOsNetId()) || !hasText(preset.getOsSubNetId())) {
                throw new BaseException(ErrorCode.INSTANCE_SHARED_NETWORK_INVALID);
            }
            var network = openStackClient.getNetwork(region, preset.getOsProjectId(), preset.getOsNetId());
            var subnet = openStackClient.getSubnet(region, preset.getOsProjectId(), preset.getOsSubNetId());
            if (network == null || !network.isShared() || !preset.getOsNetId().equals(network.getId())
                    || subnet == null || !preset.getOsSubNetId().equals(subnet.getId())
                    || !network.getId().equals(subnet.getNetworkId())) {
                throw new BaseException(ErrorCode.INSTANCE_SHARED_NETWORK_INVALID);
            }
            return requested.withParentNetwork(network.getId(), subnet.getId());
        } catch (BaseException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BaseException(ErrorCode.INSTANCE_SHARED_NETWORK_INVALID, exception);
        }
    }

    private static boolean hasText(String value) { return value != null && !value.isBlank(); }

    private static void requirePositive(Duration value) {
        if (value == null || value.isZero() || value.isNegative()) throw new BaseException(ErrorCode.INSTANCE_CREATION_CONFIG_INVALID);
    }
}
