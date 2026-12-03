package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.repo.HypervisorTypeRepo;
import cn.veryai.arcreactor.repo.ImageCategoryRepo;
import cn.veryai.arcreactor.web.params.SaveImageCategoryParam;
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
public class ImageCategoryService {
    private final ImageCategoryRepo repo;
    private final HypervisorTypeRepo hypervisorTypeRepo;

    public List<ImageCategoryEntity> list(String hypervisorTypeId) {
        return repo.findByHypervisorTypeId(hypervisorTypeId);
    }

    public ImageCategoryEntity get(String id) {
        ImageCategoryEntity entity = repo.findById(id);
        if (entity == null) {
            throw new BaseException(ErrorCode.IMAGE_CATEGORY_NOT_FOUND);
        }
        return entity;
    }

    @Transactional
    public ImageCategoryEntity create(SaveImageCategoryParam param) {
        ImageCategoryEntity entity = toEntity(UUID.randomUUID().toString(), param);
        try {
            repo.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.IMAGE_CATEGORY_ALREADY_EXISTS);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public ImageCategoryEntity update(String id, SaveImageCategoryParam param) {
        get(id);
        ImageCategoryEntity entity = toEntity(id, param);
        try {
            int updated = repo.update(entity);
            // MySQL may report zero for an unchanged row; distinguish it from a missing row.
            if (updated == 0) get(id);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.IMAGE_CATEGORY_ALREADY_EXISTS);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.RESOURCE_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public void delete(String id) {
        try {
            if (repo.deleteById(id) == 0) {
                throw new BaseException(ErrorCode.IMAGE_CATEGORY_NOT_FOUND);
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.IMAGE_CATEGORY_STILL_REFERENCED);
        }
    }

    private ImageCategoryEntity toEntity(String id, SaveImageCategoryParam param) {
        ImageCategoryEntity entity = new ImageCategoryEntity();
        BeanUtils.copyProperties(param, entity, ImageCategoryEntity.F.hypervisorTypes);
        entity.setId(id);
        for (String hypervisorTypeId : param.getHypervisorTypes()) {
            HypervisorTypeEntity type = hypervisorTypeRepo.findById(hypervisorTypeId);
            if (type == null) {
                throw new BaseException(ErrorCode.HYPERVISOR_TYPE_NOT_FOUND);
            }
            entity.getHypervisorTypes().add(type.getId());
        }
        return entity;
    }
}
