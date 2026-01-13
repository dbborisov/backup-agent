package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.OracleProfileEntity;

public interface OracleProfileRepository extends JpaRepository<OracleProfileEntity, Long> {
    Optional<OracleProfileEntity> findByName(String name);
}
