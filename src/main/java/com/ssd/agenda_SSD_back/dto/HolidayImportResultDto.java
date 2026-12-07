package com.ssd.agenda_SSD_back.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Resumo da troca de um ano de feriados. Comparado por data: uma data que só
 * existe na lista nova é "added", uma que sumiu é "removed", e a mesma data
 * com título, tipo ou horário diferente é "changed". Feriado que mudou de dia
 * conta como 1 removido + 1 novo (juntar os dois é papel da prévia no front).
 */
public record HolidayImportResultDto(
        @Schema(description = "Ano importado", example = "2027") int year,
        @Schema(description = "Quantos feriados o ano tem agora", example = "22") int total,
        @Schema(description = "Datas que passaram a ser feriado", example = "1") int added,
        @Schema(description = "Datas que continuam feriado, com título, tipo ou horário diferente", example = "0") int changed,
        @Schema(description = "Datas que deixaram de ser feriado", example = "1") int removed
) {
}
