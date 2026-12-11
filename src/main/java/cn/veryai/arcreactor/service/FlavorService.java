package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.entity.FlavorEntity;
import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.repo.FlavorRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.repo.CpuTypeRepo;
import cn.veryai.arcreactor.repo.RamTypeRepo;
import cn.veryai.arcreactor.repo.DiskTypeRepo;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.RegionRepo;
import cn.veryai.arcreactor.web.params.SaveFlavorParam;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.openstack4j.model.compute.Flavor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FlavorService {
  private final FlavorRepo flavorRepo;
  private final HypervisorTypeRepo hypervisorTypeRepo;
  private final CpuTypeRepo cpuTypeRepo;
  private final RamTypeRepo ramTypeRepo;
  private final DiskTypeRepo diskTypeRepo;
  private final GpuTypeRepo gpuTypeRepo;
  private final RegionRepo regionRepo;
  private final OpenStackClient openStackClient;
  private final EnvironmentProfileService environmentProfileService;

  public List<FlavorEntity> list() {
    return flavorRepo.findAll();
  }

  public List<FlavorEntity> list(String regionId) {
    return regionId == null ? list() : flavorRepo.findByRegionId(regionId);
  }

  public FlavorEntity get(String id) {
    FlavorEntity entity = flavorRepo.findById(id);
    if (entity == null) {
      throw new BaseException(ErrorCode.FLAVOR_NOT_FOUND);
    }
    return entity;
  }

  @Transactional
  public FlavorEntity create(SaveFlavorParam param) {
    if (regionRepo.findById(param.getRegionId()) == null) {
      throw new BaseException(ErrorCode.REGION_NOT_FOUND);
    }
    if (hypervisorTypeRepo.findById(param.getHypervisorType()) == null) {
      throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);
    }
    if (cpuTypeRepo.findById(param.getCpuTypeId()) == null) {
      throw new BaseException(ErrorCode.CPU_TYPE_NOT_FOUND);
    }
    if (ramTypeRepo.findById(param.getRamTypeId()) == null) {
      throw new BaseException(ErrorCode.RAM_TYPE_NOT_FOUND);
    }
    if (diskTypeRepo.findById(param.getDiskTypeId()) == null) {
      throw new BaseException(ErrorCode.DISK_TYPE_NOT_FOUND);
    }
    if (StringUtils.isNotBlank(param.getGpuTypeId())
        && gpuTypeRepo.findById(param.getGpuTypeId()) == null) {
      throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
    }

    Flavor flavor;
    try {
      flavor =
          openStackClient.createFlavor(
              param.getRegionId(),
              param.getName(),
              param.getVcpus(),
              param.getRam(),
              param.getDisk());
    } catch (Exception exception) {
      throw new BaseException(ErrorCode.FLAVOR_CREATE_FAILED, exception, param.getName());
    }
    FlavorEntity flavorEntity = new FlavorEntity();
    flavorEntity.setId(flavor.getId());
    flavorEntity.setOsFlavorId(flavor.getId());
    flavorEntity.setName(flavor.getName());
    flavorEntity.setDescription(param.getDescription());
    flavorEntity.setVcpus(flavor.getVcpus());
    flavorEntity.setNumaNodeCnt(param.getNumaNodeCnt());
    flavorEntity.setSocketCnt(param.getSocketCnt());
    // Nova reports RAM in MB; application memory uses GB (1024 MB).
    flavorEntity.setRam(flavor.getRam() / 1024);
    flavorEntity.setDisk(flavor.getDisk());

    flavorEntity.setHypervisorType(param.getHypervisorType());
    flavorEntity.setCpuTypeId(param.getCpuTypeId());
    flavorEntity.setRamTypeId(param.getRamTypeId());
    flavorEntity.setDiskTypeId(param.getDiskTypeId());
    flavorEntity.setRegionId(param.getRegionId());
    flavorEntity.setEnabled(param.isEnabled());

    if (StringUtils.isNotBlank(param.getGpuTypeId())) {
      flavorEntity.setGpuTypeId(param.getGpuTypeId());
      flavorEntity.setGpus(param.getGpus());
      GpuTypeEntity gpuType = gpuTypeRepo.findById(param.getGpuTypeId());
      flavorEntity.setVram(gpuType.getVram() * flavorEntity.getGpus());
      if (environmentProfileService.isProdProfile()) {
        Map<String, String> metadata = new HashMap<>();
        metadata.put(
                "pci_passthrough:alias", gpuType.getPciPassthroughAlias() + ":" + flavorEntity.getGpus());
        metadata.put("hw:cpu_mode", "host-passthrough");
        metadata.put("hw:cpu_policy", "dedicated");
        metadata.put("hw:mem_page_size", "1GB");
        metadata.put("hw:cpu_thread_policy", "prefer");
        metadata.put("hw:numa_nodes", String.valueOf(flavorEntity.getNumaNodeCnt()));
        metadata.put("hw:cpu_sockets", String.valueOf(flavorEntity.getSocketCnt()));
        openStackClient.updateFlavorMetaData(
                flavorEntity.getRegionId(), flavorEntity.getOsFlavorId(), metadata);

      }
    }
    flavorRepo.insert(flavorEntity);
    return flavorEntity;
  }

  @Transactional
  public void delete(String id) {
    FlavorEntity flavorEntity = get(id);
    if (flavorEntity == null) {
      throw new BaseException(ErrorCode.FLAVOR_NOT_FOUND);
    }
    flavorRepo.deleteById(id);
    openStackClient.deleteFlavor(
        flavorEntity.getRegionId(), flavorEntity.getOsFlavorId(), flavorEntity.getOsFlavorId());
  }
}
