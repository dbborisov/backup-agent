package com.backupagent.repository;

import com.backupagent.domain.PipelineStepEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface PipelineStepRepository extends JpaRepository<PipelineStepEntity, Long> {

    @Transactional(readOnly = true)
    @Query("select s from PipelineStepEntity s where s.procedure.id = ?1 order by s.ord asc")
    List<PipelineStepEntity> findByProcedureIdOrderByOrd(Long procedureId);
}
