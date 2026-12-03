package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.entity.GpuDriverEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.GpuDriverRepo;
import cn.veryai.arcreactor.web.params.SaveGpuDriverParam;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GpuDriverService {
    private final GpuDriverRepo repo;

    public List<GpuDriverEntity> list() {
        return repo.findAll();
    }

    public GpuDriverEntity get(String id) {
        GpuDriverEntity entity = repo.findById(id);
        if (entity == null) {
            throw new BaseException(ErrorCode.GPU_DRIVER_NOT_FOUND);
        }
        return entity;
    }

    @Transactional
    public GpuDriverEntity create(SaveGpuDriverParam param) {
        GpuDriverEntity entity = toEntity(UUID.randomUUID().toString(), param);
        try {
            repo.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.GPU_DRIVER_ALREADY_EXISTS);
        }
        return entity;
    }

    @Transactional
    public GpuDriverEntity update(String id, SaveGpuDriverParam param) {
        get(id);
        GpuDriverEntity entity = toEntity(id, param);
        try {
            int updated = repo.update(entity);
            // MySQL may report zero for an unchanged row; distinguish it from a missing row.
            if (updated == 0) get(id);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.GPU_DRIVER_ALREADY_EXISTS);
        }
        return entity;
    }

    @Transactional
    public void delete(String id) {
        try {
            if (repo.deleteById(id) == 0) {
                throw new BaseException(ErrorCode.GPU_DRIVER_NOT_FOUND);
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.GPU_DRIVER_STILL_REFERENCED);
        }
    }

    private GpuDriverEntity toEntity(String id, SaveGpuDriverParam param) {
        GpuDriverEntity entity = new GpuDriverEntity();
        BeanUtils.copyProperties(param, entity);
        entity.setId(id);
        return entity;
    }
}
