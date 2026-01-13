package com.backupagent.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.backupagent.domain.SftpProfileEntity;

public interface SftpProfileRepository extends JpaRepository<SftpProfileEntity, Long> {
}
