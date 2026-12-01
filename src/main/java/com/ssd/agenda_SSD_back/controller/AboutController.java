package com.ssd.agenda_SSD_back.controller;

import com.ssd.agenda_SSD_back.dto.AboutDto;
import com.ssd.agenda_SSD_back.service.AboutService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Aba "Sobre" do monitoramento — só ADMIN, mesmo padrão do BackupController.
// O /api/health continua público, mas sem contagens nem dados de backup.
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Sobre", description = "Versão, saúde e dados do sistema (somente ADMIN)")
@RequestMapping("/api/admin/about")
public class AboutController {
    private final AboutService aboutService;

    public AboutController(AboutService aboutService) {
        this.aboutService = aboutService;
    }

    @GetMapping
    @Operation(
            summary = "Versão, build, saúde do servidor, números do banco e último backup",
            description = "Usado pela aba \"Sobre\" do monitoramento."
    )
    public AboutDto getAbout() {
        return aboutService.about();
    }
}
