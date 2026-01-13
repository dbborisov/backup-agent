package com.backupagent.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.ProcedureEntity;
import com.backupagent.domain.PipelineStepEntity;

public interface PipelineStepRepository extends JpaRepository<PipelineStepEntity, Long> {
    List<PipelineStepEntity> findByProcedureOrderByOrdAsc(ProcedureEntity procedure);
}
