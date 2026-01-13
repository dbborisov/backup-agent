package com.backupagent.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.backupagent.domain.DocTypeMappingEntity;
import com.backupagent.domain.OracleProfileEntity;
import com.backupagent.domain.SftpProfileEntity;
import com.backupagent.repository.DocTypeMappingRepository;
import com.backupagent.repository.OracleProfileRepository;
import com.backupagent.repository.SftpProfileRepository;
import com.backupagent.web.dto.SetupRequest;

@Service
public class SetupService {

    private final SftpProfileRepository sftpProfileRepository;
    private final OracleProfileRepository oracleProfileRepository;
    private final DocTypeMappingRepository docTypeMappingRepository;

    public SetupService(SftpProfileRepository sftpProfileRepository,
                        OracleProfileRepository oracleProfileRepository,
                        DocTypeMappingRepository docTypeMappingRepository) {
        this.sftpProfileRepository = sftpProfileRepository;
        this.oracleProfileRepository = oracleProfileRepository;
        this.docTypeMappingRepository = docTypeMappingRepository;
    }

    public boolean isInitialSetupComplete() {
        return docTypeMappingRepository.count() > 0
                && sftpProfileRepository.count() > 0
                && oracleProfileRepository.count() > 0;
    }

    @Transactional
    public void saveInitialSetup(SetupRequest request) {
        SftpProfileEntity sftp = new SftpProfileEntity();
        sftp.setName(request.getSftpName());
        sftp.setHost(request.getSftpHost());
        sftp.setPort(request.getSftpPort());
        sftp.setUsername(request.getSftpUser());
        sftp.setPassword(request.getSftpPassword());
        sftp.setRemoteDir(request.getSftpRemoteDir());
        sftpProfileRepository.save(sftp);

        OracleProfileEntity oracle = new OracleProfileEntity();
        oracle.setName(request.getOracleName());
        oracle.setJdbcUrl(request.getOracleUrl());
        oracle.setUsername(request.getOracleUser());
        oracle.setPassword(request.getOraclePassword());
        oracleProfileRepository.save(oracle);

        DocTypeMappingEntity mapping = new DocTypeMappingEntity();
        mapping.setExtension(request.getDocExtension().toUpperCase());
        mapping.setDocTypeId(request.getDocTypeId());
        docTypeMappingRepository.save(mapping);
    }
}
