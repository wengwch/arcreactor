package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.hypervisor.command.DrainHypervisor;
import cn.veryai.arcreactor.actor.hypervisor.command.EnableHypervisor;
import cn.veryai.arcreactor.actor.hypervisor.command.EnterMaintenance;
import cn.veryai.arcreactor.actor.hypervisor.command.HypervisorCommand;
import cn.veryai.arcreactor.actor.hypervisor.command.UpdateCapacity;
import cn.veryai.arcreactor.actor.hypervisor.model.ResourceCapacity;
import cn.veryai.arcreactor.actor.hypervisor.model.ResourceUsage;
import cn.veryai.arcreactor.actor.hypervisor.reply.ActionReply;
import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.enums.HypervisorStatus;
import cn.veryai.arcreactor.repo.HypervisorHostRepo;
import cn.veryai.arcreactor.repo.CpuTypeRepo;
import cn.veryai.arcreactor.repo.RamTypeRepo;
import cn.veryai.arcreactor.repo.DiskTypeRepo;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.web.params.UpdateHypervisorHostParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HypervisorHostService {
  private final HypervisorHostRepo hypervisorHostRepo;
  private final CpuTypeRepo cpuTypeRepo;
  private final RamTypeRepo ramTypeRepo;
  private final DiskTypeRepo diskTypeRepo;
  private final GpuTypeRepo gpuTypeRepo;
  private final HypervisorTypeRepo hypervisorTypeRepo;
  private final PekkoRuntime pekkoRuntime;

  public List<HypervisorHostEntity> list() {
    return hypervisorHostRepo.findAll();
  }

  public List<HypervisorHostEntity> listGpuAvailability() {
    return hypervisorHostRepo.findAllGpuAvailability();
  }

  public List<HypervisorHostEntity> listGpuAvailability(String hypervisorTypeId) {
    return hypervisorHostRepo.findGpuAvailabilityByHypervisorTypeId(hypervisorTypeId);
  }

  public HypervisorHostEntity get(String id) {
    HypervisorHostEntity entity = hypervisorHostRepo.findById(id);
    if (entity == null) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_NOT_FOUND);
    }
    return entity;
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void setMaintenancePlan(String id, Instant expectedMaintenanceTime) {
    get(id);
    var system = pekkoRuntime.getActorSystem();
    ActionReply reply;
    try {
      reply =
          AskPattern.<HypervisorCommand, ActionReply>ask(
                  pekkoRuntime.hypervisorActor(id),
                  replyTo -> new DrainHypervisor(expectedMaintenanceTime, replyTo),
                  pekkoRuntime.getConfig().getAskTimeout(),
                  system.scheduler())
              .toCompletableFuture()
              .get();
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new BaseException(ErrorCode.HYPERVISOR_DRAIN_INTERRUPTED, exception);
    } catch (ExecutionException exception) {
      Throwable cause = exception.getCause();
      ErrorCode errorCode =
          cause instanceof TimeoutException
              ? ErrorCode.HYPERVISOR_DRAIN_TIMEOUT
              : ErrorCode.HYPERVISOR_DRAIN_UNCONFIRMED;
      throw new BaseException(errorCode, cause);
    }
    if (!reply.success()) {
      log.warn("Hypervisor drain rejected: hypervisorId={}, detail={}", id, reply.detail());
      throw new BaseException(ErrorCode.HYPERVISOR_DRAIN_REJECTED);
    }

    // The projection writes the plan to the host and the instances listed in the drain event in one transaction.
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void setMaintenance(String id) {
    get(id);
    var system = pekkoRuntime.getActorSystem();
    ActionReply reply;
    try {
      reply =
          AskPattern.<HypervisorCommand, ActionReply>ask(
                  pekkoRuntime.hypervisorActor(id),
                  EnterMaintenance::new,
                  pekkoRuntime.getConfig().getAskTimeout(),
                  system.scheduler())
              .toCompletableFuture()
              .get();
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new BaseException(ErrorCode.HYPERVISOR_MAINTENANCE_INTERRUPTED, exception);
    } catch (ExecutionException exception) {
      Throwable cause = exception.getCause();
      ErrorCode errorCode =
          cause instanceof TimeoutException
              ? ErrorCode.HYPERVISOR_MAINTENANCE_TIMEOUT
              : ErrorCode.HYPERVISOR_MAINTENANCE_UNCONFIRMED;
      throw new BaseException(errorCode, cause);
    }
    if (!reply.success()) {
      log.warn("Hypervisor maintenance rejected: hypervisorId={}, detail={}", id, reply.detail());
      throw new BaseException(ErrorCode.HYPERVISOR_MAINTENANCE_REJECTED);
    }
    // The persisted maintenance event updates the host status through the projection.
  }

  @Transactional
  public void enable(String id) {
    HypervisorHostEntity host = hypervisorHostRepo.findByIdForUpdate(id);
    if (host == null) throw new BaseException(ErrorCode.HYPERVISOR_HOST_NOT_FOUND);
    if (host.getHypervisorStatus() != HypervisorStatus.MAINTENANCE) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_MAINTENANCE_REQUIRED);
    }
    if (StringUtils.isAnyBlank(
        host.getHypervisorType(), host.getCpuType(), host.getRamType(), host.getDiskType())) {
      throw new BaseException(ErrorCode.HYPERVISOR_ENABLE_TYPES_REQUIRED);
    }
    if (StringUtils.isNotBlank(host.getGpuType()) && host.getGpus() <= 0) {
      throw new BaseException(ErrorCode.HYPERVISOR_ENABLE_GPU_COUNT_INVALID);
    }
    ResourceCapacity capacity;
    ResourceUsage baselineUsage;
    try {
      capacity = new ResourceCapacity(host.getVcpus(), host.getRam(), host.getDisk(),
          host.getGpus());
      baselineUsage = new ResourceUsage(host.getUsedVcpus(), host.getUsedRam(),
          host.getUsedDisk(), host.getUsedGpus());
    } catch (IllegalArgumentException exception) {
      throw new BaseException(ErrorCode.HYPERVISOR_CAPACITY_INVALID, exception);
    }

    var system = pekkoRuntime.getActorSystem();
    var hypervisorActor = pekkoRuntime.hypervisorActor(id);
    try {
      ActionReply capacityReply =
          AskPattern.<HypervisorCommand, ActionReply>ask(
                  hypervisorActor,
                  replyTo -> new UpdateCapacity(capacity, baselineUsage, replyTo),
                  pekkoRuntime.getConfig().getAskTimeout(),
                  system.scheduler())
              .toCompletableFuture()
              .get();
      if (!capacityReply.success()) {
        log.warn("Hypervisor capacity update rejected: hypervisorId={}, detail={}", id, capacityReply.detail());
        throw new BaseException(ErrorCode.HYPERVISOR_CAPACITY_UPDATE_REJECTED);
      }

      ActionReply enableReply =
          AskPattern.<HypervisorCommand, ActionReply>ask(
                  hypervisorActor,
                  EnableHypervisor::new,
                  pekkoRuntime.getConfig().getAskTimeout(),
                  system.scheduler())
              .toCompletableFuture()
              .get();
      if (!enableReply.success()) {
        log.warn("Hypervisor enable rejected: hypervisorId={}, detail={}", id, enableReply.detail());
        throw new BaseException(ErrorCode.HYPERVISOR_ENABLE_REJECTED);
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new BaseException(ErrorCode.HYPERVISOR_ENABLE_INTERRUPTED, exception);
    } catch (ExecutionException exception) {
      Throwable cause = exception.getCause();
      ErrorCode errorCode =
          cause instanceof TimeoutException
              ? ErrorCode.HYPERVISOR_ENABLE_TIMEOUT
              : ErrorCode.HYPERVISOR_ENABLE_UNCONFIRMED;
      throw new BaseException(errorCode, cause);
    }
    // The persisted enable event updates the host status through the projection.
  }

  @Transactional
  public HypervisorHostEntity update(String id, UpdateHypervisorHostParam param) {
    HypervisorHostEntity entity = hypervisorHostRepo.findByIdForUpdate(id);
    if (entity == null) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_NOT_FOUND);
    }
    if (entity.getHypervisorStatus() != HypervisorStatus.MAINTENANCE) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_MAINTENANCE_REQUIRED);
    }
    entity.setName(param.getName());
    entity.setDescription(param.getDescription());
    entity.setHypervisorType(param.getHypervisorType());
    entity.setCpuType(param.getCpuType());
    entity.setRamType(param.getRamType());
    entity.setDiskType(param.getDiskType());
    entity.setGpuType(param.getGpuType());
    entity.setGpus(param.getGpus());
    validate(entity);
    try {
      // The locked row remains in maintenance; an unchanged update may affect zero rows.
      hypervisorHostRepo.update(entity);
    } catch (DuplicateKeyException exception) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_ALREADY_EXISTS);
    } catch (DataIntegrityViolationException exception) {
      throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION);
    }
    return entity;
  }

  @Transactional
  public void delete(String id) {
    try {
      if (hypervisorHostRepo.deleteById(id) == 0) {
        throw new BaseException(ErrorCode.HYPERVISOR_HOST_NOT_FOUND);
      }
    } catch (DataIntegrityViolationException exception) {
      throw new BaseException(ErrorCode.HYPERVISOR_HOST_STILL_REFERENCED);
    }
  }

  private void validate(HypervisorHostEntity entity) {
    if (entity.getCpuType() != null && cpuTypeRepo.findById(entity.getCpuType()) == null) {
      throw new BaseException(ErrorCode.CPU_TYPE_NOT_FOUND);
    }
    if (entity.getRamType() != null && ramTypeRepo.findById(entity.getRamType()) == null) {
      throw new BaseException(ErrorCode.RAM_TYPE_NOT_FOUND);
    }
    if (entity.getDiskType() != null && diskTypeRepo.findById(entity.getDiskType()) == null) {
      throw new BaseException(ErrorCode.DISK_TYPE_NOT_FOUND);
    }
    if (entity.getGpuType() != null && gpuTypeRepo.findById(entity.getGpuType()) == null) {
      throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
    }
    if (entity.getHypervisorType() != null
        && hypervisorTypeRepo.findById(entity.getHypervisorType()) == null) {
      throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);
    }
  }
}
