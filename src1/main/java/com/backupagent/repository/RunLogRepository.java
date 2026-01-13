package com.backupagent.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.RunEntity;
import com.backupagent.domain.RunLogEntity;

public interface RunLogRepository extends JpaRepository<RunLogEntity, Long> {
    List<RunLogEntity> findByRunOrderByLoggedAtAsc(RunEntity run);
}
