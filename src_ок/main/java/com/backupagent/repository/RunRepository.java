package com.backupagent.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

import com.backupagent.domain.RunEntity;
import com.backupagent.domain.RunStatus;

public interface RunRepository extends JpaRepository<RunEntity, Long> {

    Optional<RunEntity> findTopByProcedureIdOrderByStartedAtDesc(Long procedureId);

    boolean existsByProcedureIdAndStatus(Long procedureId, RunStatus status);
}
