package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.GlobalParameterHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GlobalParameterHistoryRepository extends JpaRepository<GlobalParameterHistoryEntity, UUID> {

    List<GlobalParameterHistoryEntity> findByParameterCodeOrderByEffectiveFromDesc(String parameterCode);
}
