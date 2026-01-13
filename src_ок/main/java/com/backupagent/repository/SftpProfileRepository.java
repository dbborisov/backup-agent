package com.backupagent.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.SftpProfileEntity;

public interface SftpProfileRepository extends JpaRepository<SftpProfileEntity, Long> {
    Optional<SftpProfileEntity> findByName(String name);
}
