package com.ssd.agenda_SSD_back.service;

import com.ssd.agenda_SSD_back.dto.AboutDto;
import com.ssd.agenda_SSD_back.entity.Meeting;
import com.ssd.agenda_SSD_back.repository.MeetingRepository;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Dados da aba "Sobre" do monitoramento (só ADMIN, ver AboutController):
 * versão/build/commit do servidor, saúde, números do banco e último backup.
 * Fica separado do /api/health porque aquele é público, e contagem de
 * reuniões/usuários ou caminho de backup não devem ficar abertos.
 */
@Service
public class AboutService {

    private final ObjectProvider<BuildProperties> buildProperties;
    private final ObjectProvider<GitProperties> gitProperties;
    private final JdbcTemplate jdbcTemplate;
    private final MeetingRepository meetingRepository;
    private final UserRepository userRepository;
    private final DatabaseBackupService backupService;

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    public AboutService(ObjectProvider<BuildProperties> buildProperties,
                        ObjectProvider<GitProperties> gitProperties,
                        JdbcTemplate jdbcTemplate,
                        MeetingRepository meetingRepository,
                        UserRepository userRepository,
                        DatabaseBackupService backupService) {
        this.buildProperties = buildProperties;
        this.gitProperties = gitProperties;
        this.jdbcTemplate = jdbcTemplate;
        this.meetingRepository = meetingRepository;
        this.userRepository = userRepository;
        this.backupService = backupService;
    }

    /** Versão do pom.xml (build-info). Rodando direto da IDE, sem build-info, devolve "dev". */
    public String version() {
        BuildProperties build = buildProperties.getIfAvailable();
        return build != null ? build.getVersion() : "dev";
    }

    public AboutDto about() {
        BuildProperties build = buildProperties.getIfAvailable();
        GitProperties git = gitProperties.getIfAvailable();
        var runtimeBean = ManagementFactory.getRuntimeMXBean();
        Runtime runtime = Runtime.getRuntime();

        AboutDto dto = new AboutDto();
        dto.setVersion(version());
        dto.setBuildTime(build != null ? build.getTime() : null);
        dto.setCommit(git != null ? git.getShortCommitId() : null);
        dto.setCommitTime(git != null ? git.getCommitTime() : null);
        dto.setJavaVersion(System.getProperty("java.version"));
        dto.setStartedAt(Instant.ofEpochMilli(runtimeBean.getStartTime()));
        dto.setUptimeSeconds(runtimeBean.getUptime() / 1000);
        dto.setMemoryUsedMb((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024));
        dto.setMemoryTotalMb(runtime.totalMemory() / (1024 * 1024));
        dto.setMemoryMaxMb(runtime.maxMemory() / (1024 * 1024));

        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dto.setDatabaseUp(true);
        } catch (Exception e) {
            dto.setDatabaseUp(false);
        }
        dto.setDatabaseSizeBytes(databaseFileSize());

        // Poucas centenas de reuniões: contar em memória é simples e barato.
        List<Meeting> meetings = meetingRepository.findAll();
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();
        dto.setMeetingsTotal(meetings.size());
        dto.setMeetingsUpcoming(meetings.stream()
                .filter(m -> m.getMeetingDate().isAfter(today)
                        || (m.getMeetingDate().isEqual(today) && m.getTimeEnd().isAfter(now)))
                .count());
        dto.setActiveUsers(userRepository.findAll().stream().filter(u -> u.isEnabled()).count());

        backupService.latestBackup().ifPresent(b -> {
            dto.setLastBackupFile(b.getFileName().toString());
            try {
                dto.setLastBackupAt(Files.getLastModifiedTime(b).toInstant());
            } catch (IOException e) {
                // sem data, fica só o nome
            }
        });

        return dto;
    }

    /**
     * Tamanho do arquivo do H2 (ex.: jdbc:h2:file:./data/agendadb;... →
     * ./data/agendadb.mv.db). Nulo se o banco não for um arquivo H2.
     */
    private Long databaseFileSize() {
        String prefix = "jdbc:h2:file:";
        if (datasourceUrl == null || !datasourceUrl.startsWith(prefix)) return null;
        String path = datasourceUrl.substring(prefix.length()).split(";")[0];
        Path file = Paths.get(path + ".mv.db");
        try {
            return Files.exists(file) ? Files.size(file) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
