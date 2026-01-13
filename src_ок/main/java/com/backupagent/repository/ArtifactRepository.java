package com.backupagent.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.ArtifactEntity;

public interface ArtifactRepository extends JpaRepository<ArtifactEntity, Long> {
}
