package com.codepath.academic.domain.repository;

import com.codepath.academic.domain.model.CourseTemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseTemplateRepository extends JpaRepository<CourseTemplateEntity, String> {

    List<CourseTemplateEntity> findByActiveTrueOrderByNameAsc();
}
