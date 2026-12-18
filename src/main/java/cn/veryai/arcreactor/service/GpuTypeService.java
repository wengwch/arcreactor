package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.GpuDriverRepo;
import cn.veryai.arcreactor.repo.GpuTypeRepo;
import cn.veryai.arcreactor.web.params.SaveGpuTypeParam;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GpuTypeService {
    private final GpuTypeRepo repo;
    private final GpuDriverRepo gpuDriverRepo;

    public List<GpuTypeEntity> list(Boolean madeInChina) {
        List<GpuTypeEntity> types = repo.findAll();
        if (madeInChina == null) {
            return types;
        }
        return types.stream()
                .filter(type -> type.isMadeInChina() == madeInChina)
                .toList();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public GpuTypeEntity findById(String id) {
        return repo.findCachedById(id);
    }

    public GpuTypeEntity get(String id) {
        GpuTypeEntity entity = repo.findById(id);
        if (entity == null) {
            throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
        }
        return entity;
    }

    @Transactional
    public GpuTypeEntity create(SaveGpuTypeParam param) {
        GpuTypeEntity entity = toEntity(UUID.randomUUID().toString(), param);
        validateGpuDriver(entity.getGpuDriverId());
        try {
            repo.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.GPU_TYPE_ALREADY_EXISTS);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public GpuTypeEntity update(String id, SaveGpuTypeParam param) {
        get(id);
        GpuTypeEntity entity = toEntity(id, param);
        validateGpuDriver(entity.getGpuDriverId());
        try {
            int updated = repo.update(entity);
            // MySQL may report zero for an unchanged row; distinguish it from a missing row.
            if (updated == 0) get(id);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.GPU_TYPE_ALREADY_EXISTS);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public void delete(String id) {
        try {
            if (repo.deleteById(id) == 0) {
                throw new BaseException(ErrorCode.GPU_TYPE_NOT_FOUND);
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.GPU_TYPE_STILL_REFERENCED);
        }
    }

    private void validateGpuDriver(String id) {
        if (id != null && gpuDriverRepo.findById(id) == null) {
            throw new BaseException(ErrorCode.GPU_DRIVER_NOT_FOUND);
        }
    }

    private GpuTypeEntity toEntity(String id, SaveGpuTypeParam param) {
        GpuTypeEntity entity = new GpuTypeEntity();
        BeanUtils.copyProperties(param, entity);
        entity.setId(id);
        return entity;
    }
}
