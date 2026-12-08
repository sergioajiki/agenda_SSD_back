package com.ssd.agenda_SSD_back.controller;

import com.ssd.agenda_SSD_back.dto.HolidayDto;
import com.ssd.agenda_SSD_back.dto.HolidayImportResultDto;
import com.ssd.agenda_SSD_back.dto.HolidayYearDto;
import com.ssd.agenda_SSD_back.service.HolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

// Feriados da agenda. A leitura é pública — a TV da recepção busca sem estar
// logada, mesmo padrão de GET /api/meeting — e só a importação exige ADMIN.
@RestController
@Tag(name = "Feriados", description = "Feriados e pontos facultativos, importados de planilha por ano")
@RequestMapping("/api/holidays")
public class HolidayController {
    private final HolidayService holidayService;

    public HolidayController(HolidayService holidayService) {
        this.holidayService = holidayService;
    }

    @GetMapping
    @Operation(summary = "Listar feriados de um período", description = "Feriados de from a to (inclusive, aaaa-mm-dd), em ordem de data. Período de até 400 dias (público)")
    public List<HolidayDto> getHolidays(
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return holidayService.findBetween(from, to);
    }

    @GetMapping("/years")
    @Operation(summary = "Anos com feriados gravados", description = "Cada ano que tem feriados e quantos são (público)")
    public List<HolidayYearDto> getYears() {
        return holidayService.findYears();
    }

    @PutMapping("/{year}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Trocar os feriados de um ano", description = "Substitui todos os feriados do ano pelos da lista, numa transação só (nada é gravado se alguma linha for inválida). Lista vazia apaga o ano. Não altera reuniões. Somente ADMIN")
    public HolidayImportResultDto replaceYear(@PathVariable int year,
                                              @RequestBody List<HolidayDto> items,
                                              Authentication authentication) {
        return holidayService.replaceYear(year, items, authentication.getName());
    }

    @PostMapping("/day")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Incluir um feriado", description = "Inclui um dia, sem mexer nos outros feriados do ano. Recusa se a data já tiver feriado. Somente ADMIN")
    public ResponseEntity<HolidayDto> addDay(@RequestBody HolidayDto item, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(holidayService.addDay(item, authentication.getName()));
    }

    @PutMapping("/day/{date}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Alterar um feriado", description = "Altera o feriado da data do caminho (aaaa-mm-dd). A data do corpo pode ser outra: o feriado muda de dia, se ela estiver livre. Somente ADMIN")
    public HolidayDto updateDay(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                @RequestBody HolidayDto item,
                                Authentication authentication) {
        return holidayService.updateDay(date, item, authentication.getName());
    }

    @DeleteMapping("/day/{date}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Excluir um feriado", description = "Exclui o feriado da data (aaaa-mm-dd). Não altera reuniões. Somente ADMIN")
    public ResponseEntity<Void> deleteDay(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                          Authentication authentication) {
        holidayService.deleteDay(date, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
