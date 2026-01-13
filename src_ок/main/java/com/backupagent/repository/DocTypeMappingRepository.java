package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.DocTypeMappingEntity;

public interface DocTypeMappingRepository extends JpaRepository<DocTypeMappingEntity, Long> {
    Optional<DocTypeMappingEntity> findByExtension(String extension);
}
