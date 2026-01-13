package com.backupagent.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.RunEntity;

public interface RunRepository extends JpaRepository<RunEntity, Long> {
}
