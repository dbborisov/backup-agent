package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.ProcedureEntity;

public interface ProcedureRepository extends JpaRepository<ProcedureEntity, Long> {
    Optional<ProcedureEntity> findByName(String name);
}
