package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.ProcessedRemoteEntity;
import com.backupagent.domain.ProcedureEntity;

public interface ProcessedRemoteRepository extends JpaRepository<ProcessedRemoteEntity, Long> {
    Optional<ProcessedRemoteEntity> findByProcedureAndRemotePath(ProcedureEntity procedure, String remotePath);
}
