package com.codepath.iam.domain.repository;

import com.codepath.iam.domain.model.GlobalParameterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GlobalParameterRepository extends JpaRepository<GlobalParameterEntity, String> {

    List<GlobalParameterEntity> findAllByOrderByCodeAsc();
}
