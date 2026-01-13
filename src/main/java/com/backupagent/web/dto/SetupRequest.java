package com.backupagent.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class SetupRequest {

    @NotBlank
    @Size(max = 64)
    private String sftpName;

    @NotBlank
    @Size(max = 120)
    private String sftpHost;

    @NotNull
    private Integer sftpPort = 22;

    @NotBlank
    @Size(max = 120)
    private String sftpUser;

    @Size(max = 120)
    private String sftpPassword;

    @Size(max = 240)
    private String sftpRemoteDir;

    @NotBlank
    @Size(max = 64)
    private String oracleName;

    @NotBlank
    @Size(max = 240)
    private String oracleUrl;

    @NotBlank
    @Size(max = 120)
    private String oracleUser;

    @Size(max = 240)
    private String oraclePassword;

    @NotBlank
    @Size(max = 12)
    private String docExtension;

    @NotNull
    private Long docTypeId;

    public String getSftpName() {
        return sftpName;
    }

    public void setSftpName(String sftpName) {
        this.sftpName = sftpName;
    }

    public String getSftpHost() {
        return sftpHost;
    }

    public void setSftpHost(String sftpHost) {
        this.sftpHost = sftpHost;
    }

    public Integer getSftpPort() {
        return sftpPort;
    }

    public void setSftpPort(Integer sftpPort) {
        this.sftpPort = sftpPort;
    }

    public String getSftpUser() {
        return sftpUser;
    }

    public void setSftpUser(String sftpUser) {
        this.sftpUser = sftpUser;
    }

    public String getSftpPassword() {
        return sftpPassword;
    }

    public void setSftpPassword(String sftpPassword) {
        this.sftpPassword = sftpPassword;
    }

    public String getSftpRemoteDir() {
        return sftpRemoteDir;
    }

    public void setSftpRemoteDir(String sftpRemoteDir) {
        this.sftpRemoteDir = sftpRemoteDir;
    }

    public String getOracleName() {
        return oracleName;
    }

    public void setOracleName(String oracleName) {
        this.oracleName = oracleName;
    }

    public String getOracleUrl() {
        return oracleUrl;
    }

    public void setOracleUrl(String oracleUrl) {
        this.oracleUrl = oracleUrl;
    }

    public String getOracleUser() {
        return oracleUser;
    }

    public void setOracleUser(String oracleUser) {
        this.oracleUser = oracleUser;
    }

    public String getOraclePassword() {
        return oraclePassword;
    }

    public void setOraclePassword(String oraclePassword) {
        this.oraclePassword = oraclePassword;
    }

    public String getDocExtension() {
        return docExtension;
    }

    public void setDocExtension(String docExtension) {
        this.docExtension = docExtension;
    }

    public Long getDocTypeId() {
        return docTypeId;
    }

    public void setDocTypeId(Long docTypeId) {
        this.docTypeId = docTypeId;
    }
}
