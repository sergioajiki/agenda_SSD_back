package com.ssd.agenda_SSD_back.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** Resposta de GET /api/admin/about — aba "Sobre" do monitoramento. */
public class AboutDto {
    @Schema(description = "Versão do sistema (pom.xml)")
    private String version;

    @Schema(description = "Data/hora do build do servidor")
    private Instant buildTime;

    @Schema(description = "Commit do build (abreviado)")
    private String commit;

    @Schema(description = "Data/hora do commit")
    private Instant commitTime;

    @Schema(description = "Versão do Java")
    private String javaVersion;

    @Schema(description = "Quando o servidor subiu")
    private Instant startedAt;

    @Schema(description = "Tempo no ar, em segundos")
    private long uptimeSeconds;

    @Schema(description = "Memória usada (MB)")
    private long memoryUsedMb;

    @Schema(description = "Memória reservada (MB)")
    private long memoryTotalMb;

    @Schema(description = "Memória máxima (MB)")
    private long memoryMaxMb;

    @Schema(description = "Banco respondendo")
    private boolean databaseUp;

    @Schema(description = "Tamanho do arquivo do banco, em bytes")
    private Long databaseSizeBytes;

    @Schema(description = "Reuniões cadastradas")
    private long meetingsTotal;

    @Schema(description = "Reuniões que ainda vão acontecer")
    private long meetingsUpcoming;

    @Schema(description = "Usuários ativos")
    private long activeUsers;

    @Schema(description = "Nome do backup mais recente na pasta de backups")
    private String lastBackupFile;

    @Schema(description = "Data/hora do backup mais recente")
    private Instant lastBackupAt;

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Instant getBuildTime() {
        return buildTime;
    }

    public void setBuildTime(Instant buildTime) {
        this.buildTime = buildTime;
    }

    public String getCommit() {
        return commit;
    }

    public void setCommit(String commit) {
        this.commit = commit;
    }

    public Instant getCommitTime() {
        return commitTime;
    }

    public void setCommitTime(Instant commitTime) {
        this.commitTime = commitTime;
    }

    public String getJavaVersion() {
        return javaVersion;
    }

    public void setJavaVersion(String javaVersion) {
        this.javaVersion = javaVersion;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public long getUptimeSeconds() {
        return uptimeSeconds;
    }

    public void setUptimeSeconds(long uptimeSeconds) {
        this.uptimeSeconds = uptimeSeconds;
    }

    public long getMemoryUsedMb() {
        return memoryUsedMb;
    }

    public void setMemoryUsedMb(long memoryUsedMb) {
        this.memoryUsedMb = memoryUsedMb;
    }

    public long getMemoryTotalMb() {
        return memoryTotalMb;
    }

    public void setMemoryTotalMb(long memoryTotalMb) {
        this.memoryTotalMb = memoryTotalMb;
    }

    public long getMemoryMaxMb() {
        return memoryMaxMb;
    }

    public void setMemoryMaxMb(long memoryMaxMb) {
        this.memoryMaxMb = memoryMaxMb;
    }

    public boolean isDatabaseUp() {
        return databaseUp;
    }

    public void setDatabaseUp(boolean databaseUp) {
        this.databaseUp = databaseUp;
    }

    public Long getDatabaseSizeBytes() {
        return databaseSizeBytes;
    }

    public void setDatabaseSizeBytes(Long databaseSizeBytes) {
        this.databaseSizeBytes = databaseSizeBytes;
    }

    public long getMeetingsTotal() {
        return meetingsTotal;
    }

    public void setMeetingsTotal(long meetingsTotal) {
        this.meetingsTotal = meetingsTotal;
    }

    public long getMeetingsUpcoming() {
        return meetingsUpcoming;
    }

    public void setMeetingsUpcoming(long meetingsUpcoming) {
        this.meetingsUpcoming = meetingsUpcoming;
    }

    public long getActiveUsers() {
        return activeUsers;
    }

    public void setActiveUsers(long activeUsers) {
        this.activeUsers = activeUsers;
    }

    public String getLastBackupFile() {
        return lastBackupFile;
    }

    public void setLastBackupFile(String lastBackupFile) {
        this.lastBackupFile = lastBackupFile;
    }

    public Instant getLastBackupAt() {
        return lastBackupAt;
    }

    public void setLastBackupAt(Instant lastBackupAt) {
        this.lastBackupAt = lastBackupAt;
    }
}
