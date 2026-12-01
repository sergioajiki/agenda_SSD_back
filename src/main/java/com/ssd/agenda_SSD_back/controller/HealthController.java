package com.ssd.agenda_SSD_back.controller;

import com.ssd.agenda_SSD_back.service.AboutService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${spring.application.name:agenda_SSD_back}")
    private  String appName;

    // Versão vem do pom.xml (build-info), não mais de spring.application.version.
    @Autowired
    private AboutService aboutService;

    @GetMapping
    public Map<String, Object> getHealthStatus(){
        Map<String, Object> healthStatus = new HashMap<>();

        //Informações gerais

        healthStatus.put("applicationName", appName);
        healthStatus.put("version", aboutService.version());
        healthStatus.put("status", "UP");
        healthStatus.put("timestamp", LocalDateTime.now());

        //Tempo de execução do servidor
        long uptime = ManagementFactory.getRuntimeMXBean().getUptime();
        healthStatus.put("uptime", uptime + " ms");
        healthStatus.put("uptimeSeconds", uptime / 1000);

        //Recursos do sistema
        Runtime runtime = Runtime.getRuntime();
        healthStatus.put("freeMemory", runtime.freeMemory() / (1024 * 1024) + " MB");
        healthStatus.put("totalMemory", runtime.totalMemory() / (1024 * 1024) + " MB");
        healthStatus.put("maxMemory", runtime.maxMemory() / (1024 * 1024) + " MB");

        //Verificação do Banco de Dados
        try {
            jdbcTemplate.queryForObject("Select 1", Integer.class);
            healthStatus.put("databaseStatus", "UP");
        } catch (Exception e) {
            healthStatus.put("databaseStatus", "DOWN");
            healthStatus.put("databaseError", e.getMessage());
        }

        return healthStatus;
    };
}
