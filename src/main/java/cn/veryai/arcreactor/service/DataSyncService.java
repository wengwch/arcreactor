package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.entity.ImageEntity;
import cn.veryai.arcreactor.entity.OpenstackClusterEntity;
import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.enums.HypervisorStatus;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.repo.HypervisorHostRepo;
import cn.veryai.arcreactor.repo.ImageRepo;
import cn.veryai.arcreactor.repo.OpenstackClusterRepo;
import cn.veryai.arcreactor.repo.RegionRepo;
import lombok.RequiredArgsConstructor;
import org.openstack4j.model.compute.ext.Hypervisor;
import org.openstack4j.model.image.v2.Image;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class DataSyncService {
    private final OpenStackClient openStackClient;
    private final RegionRepo regionRepo;
    private final OpenstackClusterRepo clusterRepo;
    private final HypervisorHostRepo hypervisorHostRepo;
    private final ImageRepo imageRepo;
    private final PlatformTransactionManager transactionManager;

    public void syncImages(String regionId) {
        if (regionId != null) {
            syncRegionImages(regionId);
            return;
        }
        for (RegionEntity region : regionRepo.findAll()) {
            if (!region.isEnabled()) continue;
            syncRegionImages(region.getId());
        }
    }

    private void syncRegionImages(String regionId) {
        requireSyncRegion(regionId);
        List<? extends Image> images;
        try {
            images = openStackClient.listImages(regionId);
        } catch (RuntimeException exception) {
            throw new BaseException(ErrorCode.OPENSTACK_IMAGE_LIST_FAILED, exception, regionId);
        }
        syncRegionImages(regionId, images);
    }

    private void syncRegionImages(String regionId, List<? extends Image> images) {
        // Fetch every Glance page before opening the region's database transaction.
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                for (Image image : images) {
                    if (image.getName() == null || !image.getName().startsWith("enqcloud")) continue;
                    if (imageRepo.findById(image.getId()) != null) continue;

                    ImageEntity entity = new ImageEntity();
                    entity.setId(image.getId());
                    entity.setName(image.getName());
                    entity.setOsImageId(image.getId());
                    entity.setRegionId(regionId);
                    entity.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
                    try {
                        imageRepo.insert(entity);
                    } catch (DuplicateKeyException exception) {
                        // Another sync may have inserted this ID after the existence check.
                    }
                }
            });
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION, exception);
        }
    }

    public void syncHypervisor(String id) {
        HypervisorHostEntity existing = hypervisorHostRepo.findById(id);
        if (existing == null) {
            throw new BaseException(ErrorCode.HYPERVISOR_HOST_NOT_FOUND);
        }
        String regionId = existing.getRegionId();
        if (existing.getHypervisorStatus() != HypervisorStatus.MAINTENANCE) {
            return;
        }
        if (existing.getOsHypervisorId() == null || existing.getOsHypervisorId().isBlank()) {
            throw new BaseException(ErrorCode.HYPERVISOR_OPENSTACK_ID_REQUIRED);
        }
        requireSyncRegion(regionId);

        Hypervisor hypervisor;
        try {
            hypervisor = openStackClient.getHypervisor(regionId, existing.getOsHypervisorId());
        } catch (RuntimeException exception) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_GET_FAILED, exception);
        }
        if (hypervisor == null) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_NOT_FOUND);
        }
        if (!existing.getOsHypervisorId().equals(hypervisor.getId())) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_ID_MISMATCH);
        }
        HypervisorHostEntity host = toHost(regionId, hypervisor);
        host.setId(existing.getId());
        syncHosts(regionId, List.of(host));
    }

    public void syncHypervisors(String regionId) {
        if (regionId != null) {
            syncRegionHypervisors(regionId);
            return;
        }
        for (RegionEntity region : regionRepo.findAll()) {
            if (!region.isEnabled()) continue;
            syncRegionHypervisors(region.getId());
        }
    }

    private void syncRegionHypervisors(String regionId) {
        requireSyncRegion(regionId);

        List<? extends Hypervisor> hypervisors;
        try {
            hypervisors = openStackClient.listHypervisors(regionId);
        } catch (RuntimeException exception) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_LIST_FAILED, exception);
        }
        if (hypervisors == null) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_LIST_MISSING);
        }

        Set<String> ids = new HashSet<>();
        List<HypervisorHostEntity> hosts = hypervisors.stream().map(hypervisor -> {
            HypervisorHostEntity host = toHost(regionId, hypervisor);
            if (!ids.add(host.getOsHypervisorId())) {
                throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_DUPLICATE_IDS);
            }
            return host;
        }).sorted(Comparator.comparing(HypervisorHostEntity::getOsHypervisorId)).toList();
        syncHosts(regionId, hosts);
    }

    private void requireSyncRegion(String regionId) {
        RegionEntity region = regionRepo.findById(regionId);
        if (region == null) {
            throw new BaseException(ErrorCode.REGION_NOT_FOUND);
        }
        OpenstackClusterEntity cluster = clusterRepo.findById(region.getClusterId());
        if (cluster == null) {
            throw new BaseException(ErrorCode.OPENSTACK_CLUSTER_NOT_FOUND);
        }
        if (cluster.getOsAdminDefaultProjectId() == null || cluster.getOsAdminDefaultProjectId().isBlank()) {
            throw new BaseException(ErrorCode.OPENSTACK_ADMIN_PROJECT_REQUIRED);
        }
    }

    private void syncHosts(String regionId, List<HypervisorHostEntity> hosts) {
        // Stage the full OpenStack snapshot in maintenance; enabling later submits UpdateCapacity.
        // A failed write rolls back the entire region; missing upstream hosts are retained.
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                for (HypervisorHostEntity host : hosts) {
                    var existing = hypervisorHostRepo.findByOpenstackIdForUpdate(regionId, host.getOsHypervisorId());
                    if (existing == null) {
                        hypervisorHostRepo.insert(host);
                    } else if (existing.getHypervisorStatus() == HypervisorStatus.MAINTENANCE) {
                        host.setId(existing.getId());
                        hypervisorHostRepo.upsertFromOpenstack(host);
                    }
                }
            });
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.HYPERVISOR_SYNC_CONSTRAINT_VIOLATION, exception);
        }
    }

    private HypervisorHostEntity toHost(String regionId, Hypervisor hypervisor) {
        if (hypervisor == null || hypervisor.getId() == null || hypervisor.getId().isBlank()
                || hypervisor.getHypervisorHostname() == null || hypervisor.getHypervisorHostname().isBlank()) {
            throw new BaseException(ErrorCode.OPENSTACK_HYPERVISOR_INVALID);
        }
        if (hypervisor.getVirtualCPU() < 0 || hypervisor.getVirtualUsedCPU() < 0
                || hypervisor.getLocalMemory() < 0 || hypervisor.getLocalMemoryUsed() < 0
                || hypervisor.getLocalDisk() < 0 || hypervisor.getLocalDiskUsed() < 0) {
            throw new BaseException(ErrorCode.HYPERVISOR_CAPACITY_INVALID);
        }
        HypervisorHostEntity host = new HypervisorHostEntity();
        host.setId(hypervisor.getId());
        host.setName(hypervisor.getHypervisorHostname());
        host.setHostname(hypervisor.getHypervisorHostname());
        host.setIp(hypervisor.getHostIP());
        host.setOsHypervisorId(hypervisor.getId());
        host.setVcpus(hypervisor.getVirtualCPU());
        host.setUsedVcpus(hypervisor.getVirtualUsedCPU());
        // Application memory uses GB (1024 MB); convert Nova's MB at the boundary.
        host.setRam(hypervisor.getLocalMemory() / 1024);
        host.setUsedRam(Math.ceilDiv(hypervisor.getLocalMemoryUsed(), 1024));
        host.setDisk(hypervisor.getLocalDisk());
        host.setUsedDisk(hypervisor.getLocalDiskUsed());
        host.setStatus(hypervisor.getStatus());
        host.setState(hypervisor.getState());
        host.setRegionId(regionId);
        // hypervisorType references the local hardware dictionary, not Nova's QEMU/KVM type.
        // Nova's hypervisor API does not report GPU capacity or GPU usage.
        return host;
    }
}
