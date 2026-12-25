package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.fip.model.FloatingIpState.Status;
import cn.veryai.arcreactor.actor.instance.CloudInitRenderer;
import cn.veryai.arcreactor.actor.instance.command.CreateInstance;
import cn.veryai.arcreactor.actor.instance.command.CreateInstanceForwarding;
import cn.veryai.arcreactor.actor.instance.command.DeleteInstance;
import cn.veryai.arcreactor.actor.instance.command.DeleteInstanceForwarding;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.RebootInstance;
import cn.veryai.arcreactor.actor.instance.command.RebuildInstance;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.CloudInitSpec;
import cn.veryai.arcreactor.actor.instance.model.ForwardingRequirement;
import cn.veryai.arcreactor.actor.instance.model.InstanceFlavor;
import cn.veryai.arcreactor.actor.instance.model.InstanceImage;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceSpec;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.NetworkRequirement;
import cn.veryai.arcreactor.actor.instance.model.ShareRequirement;
import cn.veryai.arcreactor.actor.instance.reply.InstanceMutationReply;
import cn.veryai.arcreactor.actor.instance.reply.InstanceReply;
import cn.veryai.arcreactor.actor.user.model.NetworkSpec;
import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.ShareSpec;
import cn.veryai.arcreactor.config.InstanceCreationProperties;
import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.entity.FlavorEntity;
import cn.veryai.arcreactor.entity.FloatingIpEntity;
import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import cn.veryai.arcreactor.entity.ImageEntity;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.CpuTypeRepo;
import cn.veryai.arcreactor.repo.DiskTypeRepo;
import cn.veryai.arcreactor.repo.FlavorRepo;
import cn.veryai.arcreactor.repo.FloatingIpRepo;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.repo.ImageCategoryRepo;
import cn.veryai.arcreactor.repo.ImageRepo;
import cn.veryai.arcreactor.repo.InstanceViewRepo;
import cn.veryai.arcreactor.repo.OpenstackClusterRepo;
import cn.veryai.arcreactor.repo.PortForwardingRepo;
import cn.veryai.arcreactor.repo.RamTypeRepo;
import cn.veryai.arcreactor.repo.RegionRepo;
import cn.veryai.arcreactor.util.RandomGenerator;
import cn.veryai.arcreactor.vo.CreateInstanceResult;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.web.params.CreateInstanceParam;
import cn.veryai.arcreactor.web.params.CreateUserForwardingParam;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.apache.pekko.japi.function.Function;
import org.openstack4j.model.manila.Share;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceService {

    private final RegionRepo regionRepo;
    private final OpenstackClusterRepo clusterRepo;
    private final FlavorRepo flavorRepo;
    private final CpuTypeRepo cpuTypeRepo;
    private final GpuTypeRepo gpuTypeRepo;
    private final RamTypeRepo ramTypeRepo;
    private final DiskTypeRepo diskTypeRepo;
    private final ImageRepo imageRepo;
    private final ImageCategoryRepo imageCategoryRepo;
    private final HypervisorTypeRepo hypervisorTypeRepo;
    private final FloatingIpRepo floatingIpRepo;
    private final InstanceViewRepo instanceViewRepo;
    private final PortForwardingRepo portForwardingRepo;
    private final InstanceQueryService instanceQueryService;
    private final InstanceCreationProperties creationProperties;
    private final CloudInitRenderer cloudInitRenderer;
    private final PekkoRuntime pekkoRuntime;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CompletionStage<CreateInstanceResult> create(CreateInstanceParam param) {
        return submit(UUID.randomUUID().toString(), UUID.randomUUID().toString(), prepareSpec(param));
    }

    /** Prepares a frozen spec without allocating cloud resources; leases persist it before payment. */
    public InstanceSpec prepareSpec(CreateInstanceParam param) {
        return prepareSpec(param.getUserId(), param);
    }

    public InstanceSpec prepareSpec(String userId, CreateInstanceParam param) {
        if (StringUtils.isBlank(userId) || userId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        RegionEntity region = regionRepo.findById(param.getRegionId());
        if (region == null) throw new BaseException(ErrorCode.REGION_NOT_FOUND);
        if (!region.isEnabled()) throw new BaseException(ErrorCode.INSTANCE_REGION_DISABLED);
        if (clusterRepo.findById(region.getClusterId()) == null) {
            throw new BaseException(ErrorCode.OPENSTACK_CLUSTER_NOT_FOUND);
        }

        FlavorEntity flavor = flavorRepo.findById(param.getFlavorId());
        if (flavor == null) throw new BaseException(ErrorCode.FLAVOR_NOT_FOUND);
        ImageCategoryEntity category = imageCategoryRepo.findById(param.getImageCategoryId());
        if (category == null) throw new BaseException(ErrorCode.IMAGE_CATEGORY_NOT_FOUND);
        if (!category.isEnabled()) throw new BaseException(ErrorCode.INSTANCE_IMAGE_UNAVAILABLE);
        HypervisorTypeEntity hypervisorType = hypervisorTypeRepo.findById(param.getHypervisorTypeId());
        if (hypervisorType == null) throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);
        validateImageCategoryAccess(category, hypervisorType.getId(), userId);
        validateResources(region, flavor, hypervisorType);

        GpuTypeEntity gpuType = flavor.getGpus() > 0 && StringUtils.isNotBlank(flavor.getGpuTypeId())
                ? gpuTypeRepo.findById(flavor.getGpuTypeId()) : null;
        String gpuDriverId = gpuType == null ? null : gpuType.getGpuDriverId();
        ImageEntity image = selectImage(category.getId(), region.getId(), gpuDriverId);

        CreationDefaults defaults = creationDefaults(userId, region, category);
        return new InstanceSpec(userId, region.getClusterId(), region.getId(),
                StringUtils.defaultIfBlank(param.getName(), hypervisorType.getName()),
                image.getOsImageId(), catalogImage(image, category), flavor.getOsFlavorId(),
                catalogFlavor(flavor, gpuType, hypervisorType),
                flavor.getVcpus(), flavor.getRam(), flavor.getDisk(), flavor.getGpus(),
                new ShareRequirement(userId, defaults.share()),
                defaults.forwarding(), defaults.network(), defaults.cloudInit(), hypervisorType.getId(),
                param.getHostname(), region.getName(), hypervisorType.getName());
    }

    private CompletionStage<InstanceWorkflowState> getState(String userId, String instanceId) {
        return AskPattern.<WorkflowCommand, InstanceWorkflowState>ask(
                        pekkoRuntime.instanceActor(instanceId),
                        GetInstanceState::new,
                        pekkoRuntime.getConfig().getAskTimeout(),
                        pekkoRuntime.getActorSystem().scheduler())
                .thenApply(state -> {
                    if (state.requestId() == null || !Objects.equals(userId, state.userId())) {
                        throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
                    }
                    return state;
                });
    }

    public CompletionStage<Void> delete(String userId, String instanceId) {
        return getState(userId, instanceId).thenCompose(ignored -> AskPattern.<WorkflowCommand, InstanceReply>ask(
                pekkoRuntime.instanceActor(instanceId), DeleteInstance::new,
                pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                .<Void>handle((reply, error) -> {
                    if (error != null) {
                        Throwable cause = error;
                        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                                && cause.getCause() != null) {
                            cause = cause.getCause();
                        }
                        throw new BaseException(cause instanceof TimeoutException
                                ? ErrorCode.INSTANCE_DELETE_TIMEOUT : ErrorCode.INSTANCE_DELETE_UNCONFIRMED, cause);
                    }
                    if (!reply.accepted()) {
                        log.warn("Instance deletion rejected: instanceId={}, detail={}", instanceId, reply.detail());
                        throw new BaseException(ErrorCode.INSTANCE_DELETE_REJECTED);
                    }
                    return null;
                }));
    }

    @Transactional
    public void updateRemark(String userId, String instanceId, String remark) {
        int updated = instanceViewRepo.updateRemark(userId, instanceId, StringUtils.defaultIfEmpty(remark, null));
        // Some JDBC configurations report zero changed rows for an identical remark.
        if (updated == 0 && !instanceViewRepo.existsByUserAndId(userId, instanceId)) {
            throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        }
    }

    public CompletionStage<InstanceMutationResult> createForwarding(String userId, String instanceId,
            CreateUserForwardingParam param) {
        InstanceViewEntity instance = requireActiveInstance(userId, instanceId,
                ErrorCode.INSTANCE_FORWARDING_REQUIRES_ACTIVE);
        Integer internalPort = param == null ? null : param.getInternalPort();
        if (internalPort == null || internalPort < 1 || internalPort > 65535) {
            throw new BaseException(ErrorCode.INSTANCE_FORWARDING_PORT_INVALID);
        }
        if (portForwardingRepo.existsByInstanceAndInternalPort(instanceId, internalPort)) {
            throw new BaseException(ErrorCode.INSTANCE_FORWARDING_PORT_IN_USE);
        }
        int limit = creationProperties.getMaxUserForwardings();
        if (portForwardingRepo.countUserForwardings(userId) >= limit) {
            throw new BaseException(ErrorCode.INSTANCE_FORWARDING_LIMIT_REACHED, limit);
        }
        List<String> floatingIpIds = availableFloatingIpIds(instance.getRegionId());
        return submitMutation(userId, instanceId,
                replyTo -> new CreateInstanceForwarding(internalPort, floatingIpIds, replyTo));
    }

    public CompletionStage<InstanceMutationResult> deleteForwarding(String userId, String instanceId, String claimId) {
        requireActiveInstance(userId, instanceId, ErrorCode.INSTANCE_FORWARDING_REQUIRES_ACTIVE);
        if (!portForwardingRepo.existsUserForwarding(instanceId, claimId)) {
            throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        return submitMutation(userId, instanceId, replyTo -> new DeleteInstanceForwarding(claimId, replyTo));
    }

    private InstanceViewEntity requireActiveInstance(String userId, String instanceId, ErrorCode inactiveError) {
        InstanceViewEntity instance = instanceQueryService.get(userId, instanceId);
        if (instance.getPhase() != InstancePhase.ACTIVE) {
            throw new BaseException(inactiveError);
        }
        return instance;
    }

    public CompletionStage<InstanceMutationResult> reboot(String userId, String instanceId) {
        requireActiveInstance(userId, instanceId, ErrorCode.INSTANCE_SERVER_OPERATION_REQUIRES_ACTIVE);
        return submitMutation(userId, instanceId, RebootInstance::new);
    }

    public CompletionStage<InstanceMutationResult> rebuild(String userId, String instanceId) {
        requireActiveInstance(userId, instanceId, ErrorCode.INSTANCE_SERVER_OPERATION_REQUIRES_ACTIVE);
        return submitMutation(userId, instanceId, RebuildInstance::new);
    }

    private CompletionStage<InstanceMutationResult> submitMutation(String userId, String instanceId,
            Function<ActorRef<InstanceMutationReply>, WorkflowCommand> command) {
        return getState(userId, instanceId).thenCompose(ignored -> askMutation(instanceId, command));
    }

    private CompletionStage<InstanceMutationResult> askMutation(String instanceId,
            Function<ActorRef<InstanceMutationReply>, WorkflowCommand> command) {
        return AskPattern.<WorkflowCommand, InstanceMutationReply>ask(
                pekkoRuntime.instanceActor(instanceId), command,
                pekkoRuntime.getConfig().getAskTimeout(), pekkoRuntime.getActorSystem().scheduler())
                .handle((reply, error) -> {
                    if (error != null) {
                        Throwable cause = error;
                        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                                && cause.getCause() != null) {
                            cause = cause.getCause();
                        }
                        throw new BaseException(cause instanceof TimeoutException
                                ? ErrorCode.INSTANCE_MUTATION_TIMEOUT : ErrorCode.INSTANCE_MUTATION_UNCONFIRMED, cause);
                    }
                    if (reply == null) throw new BaseException(ErrorCode.INSTANCE_MUTATION_UNCONFIRMED);
                    if (!reply.accepted()) {
                        log.warn("Instance mutation rejected: instanceId={}, detail={}", instanceId, reply.detail());
                        throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
                    }
                    if (StringUtils.isBlank(reply.operationId())) {
                        throw new BaseException(ErrorCode.INSTANCE_MUTATION_UNCONFIRMED);
                    }
                    return new InstanceMutationResult(reply.operationId());
                });
    }

    private CompletionStage<CreateInstanceResult> submit(String requestId, String instanceId, InstanceSpec spec) {
        return AskPattern.<WorkflowCommand, InstanceReply>ask(
                pekkoRuntime.instanceActor(instanceId),
                replyTo -> new CreateInstance(requestId, instanceId, spec, replyTo),
                pekkoRuntime.getConfig().getAskTimeout(),
                pekkoRuntime.getActorSystem().scheduler()).handle((reply, error) -> {
            if (error != null) {
                Throwable cause = error;
                while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
                    cause = cause.getCause();
                }
                throw new BaseException(cause instanceof TimeoutException
                        ? ErrorCode.INSTANCE_CREATE_TIMEOUT : ErrorCode.INSTANCE_CREATE_UNCONFIRMED, cause);
            }
            if (!reply.accepted()) {
                log.warn("Instance creation rejected: instanceId={}, requestId={}, detail={}",
                        instanceId, requestId, reply.detail());
                throw new BaseException(ErrorCode.INSTANCE_CREATE_REJECTED);
            }
            CloudInitSpec credentials = spec.cloudInit();
            return new CreateInstanceResult(instanceId, requestId, credentials.username(),
                    credentials.password(), credentials.jupyterToken());
        });
    }

    private static void validateImageCategoryAccess(ImageCategoryEntity category, String hypervisorTypeId, String userId) {
        if (!category.getUserWhitelist().isEmpty() && !category.getUserWhitelist().contains(userId)) {
            throw new BaseException(ErrorCode.INSTANCE_IMAGE_CATEGORY_USER_NOT_ALLOWED);
        }
        if (!category.getHypervisorTypeIds().isEmpty() && !category.getHypervisorTypeIds().contains(hypervisorTypeId)) {
            throw new BaseException(ErrorCode.INSTANCE_IMAGE_CATEGORY_HYPERVISOR_NOT_ALLOWED);
        }
    }

    private ImageEntity selectImage(String imageCategoryId, String regionId, String gpuDriverId) {
        Comparator<ImageEntity> imageOrder = Comparator
                .comparing((ImageEntity image) -> image.getGpuDriverId() == null)
                .thenComparing(ImageEntity::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ImageEntity::getName)
                .thenComparing(ImageEntity::getId);

        return imageRepo.findByImageCategoryId(imageCategoryId).stream()
                .filter(image -> Objects.equals(regionId, image.getRegionId()))
                .filter(InstanceService::isAvailableImage)
                .filter(image -> image.getGpuDriverId() == null
                        || Objects.equals(gpuDriverId, image.getGpuDriverId()))
                .min(imageOrder)
                .orElseThrow(() -> new BaseException(ErrorCode.INSTANCE_IMAGE_UNAVAILABLE));
    }

    private static boolean isAvailableImage(ImageEntity image) {
        return image.isEnabled() && StringUtils.isNotBlank(image.getOsImageId());
    }

    private static InstanceImage catalogImage(ImageEntity image, ImageCategoryEntity category) {
        String distro = StringUtils.firstNonBlank(image.getDistro(), category.getDistro());
        String version = StringUtils.firstNonBlank(image.getVersion(), category.getVersion());
        String displayName = (StringUtils.trimToEmpty(distro) + " " + StringUtils.trimToEmpty(version)).trim();
        return new InstanceImage(image.getImageCategoryId(), image.getId(),
                StringUtils.defaultIfBlank(displayName, image.getName()));
    }

    private InstanceFlavor catalogFlavor(FlavorEntity flavor, GpuTypeEntity gpuType, HypervisorTypeEntity host) {
        CpuTypeEntity cpu = StringUtils.isNotBlank(flavor.getCpuTypeId())
                ? cpuTypeRepo.findById(flavor.getCpuTypeId()) : null;
        String ramId = StringUtils.firstNonBlank(flavor.getRamTypeId(), host.getRamTypeId());
        String diskId = StringUtils.firstNonBlank(flavor.getDiskTypeId(), host.getDiskTypeId());
        var ram = ramId == null ? null : ramTypeRepo.findById(ramId);
        var disk = diskId == null ? null : diskTypeRepo.findById(diskId);
        return new InstanceFlavor(flavor.getId(), cpu == null ? null : cpu.getName(),
                gpuType == null ? null : gpuType.getName(), flavor.getVram(), flavor.getGpuTypeId(),
                flavor.getName(), ram == null ? null : ram.getName(), disk == null ? null : disk.getName());
    }

    private void validateResources(RegionEntity region, FlavorEntity flavor, HypervisorTypeEntity hypervisorType) {
        if (!Objects.equals(region.getId(), flavor.getRegionId())) {
            throw new BaseException(ErrorCode.INSTANCE_RESOURCE_REGION_MISMATCH);
        }
        if (!Objects.equals(hypervisorType.getId(), flavor.getHypervisorTypeId())) {
            throw new BaseException(ErrorCode.INSTANCE_FLAVOR_TYPE_MISMATCH);
        }
        if (!hypervisorType.isEnabled()) {
            throw new BaseException(ErrorCode.INSTANCE_HYPERVISOR_TYPE_DISABLED);
        }
        if (!flavor.isEnabled() || StringUtils.isBlank(flavor.getOsFlavorId())
                || flavor.getVcpus() <= 0 || flavor.getRam() <= 0 || flavor.getDisk() < 0 || flavor.getGpus() < 0) {
            throw new BaseException(ErrorCode.INSTANCE_FLAVOR_UNAVAILABLE);
        }
    }

    private List<String> availableFloatingIpIds(String regionId) {
        List<String> floatingIpIds = floatingIpRepo.findByRegionId(regionId).stream()
                .filter(ip -> ip.getStatus() == Status.ENABLED)
                .filter(ip -> StringUtils.isNoneBlank(ip.getId(), ip.getOsFloatingIpId(), ip.getFloatingIp(), ip.getOsProjectId()))
                .map(FloatingIpEntity::getId).distinct().toList();
        if (floatingIpIds.isEmpty()) throw new BaseException(ErrorCode.INSTANCE_FLOATING_IP_UNAVAILABLE);
        return floatingIpIds;
    }

    private CreationDefaults creationDefaults(String userId, RegionEntity region, ImageCategoryEntity category) {
        // A user's instances reuse the same regional share and network specification.
        List<String> floatingIpIds = availableFloatingIpIds(region.getId());
        ShareSpec share;
        NetworkRequirement network;
        CloudInitSpec cloudInit;
        ForwardingRequirement forwarding;
        try {
            cloudInit = new CloudInitSpec(category.getDefaultUser(), RandomGenerator.generatePassword(8), UUID.randomUUID().toString(),
                    creationProperties.getHostRoutes(), category.getCloudInitTemplateSuffix());
            cloudInitRenderer.validateConfiguration(cloudInit.templateSuffix());
            forwarding = new ForwardingRequirement(floatingIpIds, creationProperties.getForwardingPorts());
            if (!forwarding.internalPorts().contains(22)) {
                throw new IllegalArgumentException("forwarding-ports must include 22 for SSH connectivity checking");
            }
            share = new ShareSpec(region.getId(), null, creationProperties.getShareSize(),
                    Share.Protocol.CEPHFS, creationProperties.getShareType(), ShareKind.SYSTEM);
            network = new NetworkRequirement(creationProperties.getSegmentationId(),
                    new NetworkSpec(region.getId(), "veryai:net:" + userId,
                            creationProperties.getNetworkCidr(), creationProperties.getNetworkDns(),
                            creationProperties.getNetworkGateway()),
                    creationProperties.getParentPortBandwidthLimit(),
                    creationProperties.getSubPortBandwidthLimit());
        } catch (IllegalArgumentException | NullPointerException | CloudInitRenderer.RenderingException exception) {
            throw new BaseException(ErrorCode.INSTANCE_CREATION_CONFIG_INVALID, exception);
        }
        return new CreationDefaults(share, network, cloudInit, forwarding);
    }

    private record CreationDefaults(ShareSpec share, NetworkRequirement network,
            CloudInitSpec cloudInit, ForwardingRequirement forwarding) {}

}
