package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.repo.OpenstackClusterRepo;
import cn.veryai.arcreactor.repo.RegionRepo;
import cn.veryai.arcreactor.web.params.CreateRegionParam;
import cn.veryai.arcreactor.web.params.SaveRegionParam;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegionService {
    private final RegionRepo repo;
    private final OpenstackClusterRepo clusterRepo;

    public List<RegionEntity> list() {
        return repo.findAll();
    }

    public RegionEntity get(String id) {
        RegionEntity entity = repo.findById(id);
        if (entity == null) {
            throw new BaseException(ErrorCode.REGION_NOT_FOUND);
        }
        return entity;
    }

    @Transactional
    public RegionEntity create(CreateRegionParam param) {
        RegionEntity entity = toEntity(param.getId(), param);
        try {
            repo.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BaseException(ErrorCode.REGION_ALREADY_EXISTS);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.REGION_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public RegionEntity update(String id, SaveRegionParam param) {
        get(id);
        RegionEntity entity = toEntity(id, param);
        try {
            // MySQL may report zero when all values are unchanged.
            if (repo.update(entity) == 0) get(id);
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.REGION_CONSTRAINT_VIOLATION);
        }
        return entity;
    }

    @Transactional
    public void delete(String id) {
        try {
            if (repo.deleteById(id) == 0) {
                throw new BaseException(ErrorCode.REGION_NOT_FOUND);
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BaseException(ErrorCode.REGION_STILL_REFERENCED);
        }
    }

    public void requireCluster(String clusterId) {
        if (clusterRepo.findById(clusterId) == null) {
            throw new BaseException(ErrorCode.OPENSTACK_CLUSTER_NOT_FOUND);
        }
    }

    private RegionEntity toEntity(String id, SaveRegionParam param) {
        String clusterId = StringUtils.stripToNull(param.getClusterId());
        if (clusterId != null) {
            requireCluster(clusterId);
        }
        RegionEntity entity = new RegionEntity();
        entity.setId(id);
        entity.setName(param.getName());
        entity.setDesc(param.getDesc());
        entity.setOrderIdx(param.getOrderIdx());
        entity.setClusterId(clusterId);
        entity.setEnabled(clusterId != null && param.getEnabled());
        return entity;
    }
}
