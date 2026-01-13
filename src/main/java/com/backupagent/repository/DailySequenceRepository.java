package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.backupagent.domain.DailySequenceEntity;

import jakarta.persistence.LockModeType;

public interface DailySequenceRepository extends JpaRepository<DailySequenceEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ds from DailySequenceEntity ds where ds.prefix = :prefix and ds.yymmdd = :yymmdd")
    Optional<DailySequenceEntity> findForUpdate(@org.springframework.data.repository.query.Param("prefix") String prefix,
                                                @org.springframework.data.repository.query.Param("yymmdd") String yymmdd);
}
