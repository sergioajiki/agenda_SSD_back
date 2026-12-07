package com.ssd.agenda_SSD_back.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record HolidayYearDto(
        @Schema(description = "Ano", example = "2027") int year,
        @Schema(description = "Quantos feriados estão gravados nesse ano", example = "22") long count
) {
}
