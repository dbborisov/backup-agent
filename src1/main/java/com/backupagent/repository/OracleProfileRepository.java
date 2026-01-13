package com.backupagent.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.OracleProfileEntity;

public interface OracleProfileRepository extends JpaRepository<OracleProfileEntity, Long> {
}
