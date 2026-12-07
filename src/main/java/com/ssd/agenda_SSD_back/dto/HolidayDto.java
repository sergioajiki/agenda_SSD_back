package com.ssd.agenda_SSD_back.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssd.agenda_SSD_back.entity.Holiday;
import com.ssd.agenda_SSD_back.enums.HolidayType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalTime;

public class HolidayDto {
    @Schema(description = "Data do feriado", example = "2027-02-10")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    @Schema(description = "Nome do feriado, como veio da planilha (1 a 120 caracteres)", example = "Quarta-feira de Cinzas (ponto facultativo até às 13h)")
    private String title;

    @Schema(description = "NACIONAL, ESTADUAL, MUNICIPAL, FACULTATIVO ou FERIADO (tipo genérico, quando a planilha não informa)", example = "FACULTATIVO")
    private HolidayType type;

    @Schema(description = "Fim do expediente em dia de meio expediente (07:00 a 18:00), ou null para dia inteiro sem expediente", example = "13:00", nullable = true)
    @JsonFormat(pattern = "HH:mm")
    private LocalTime until;

    public HolidayDto() {
    }

    public HolidayDto(LocalDate date, String title, HolidayType type, LocalTime until) {
        this.date = date;
        this.title = title;
        this.type = type;
        this.until = until;
    }

    public static HolidayDto fromEntity(Holiday holiday) {
        return new HolidayDto(holiday.getDate(), holiday.getTitle(), holiday.getType(), holiday.getUntilTime());
    }

    /** Converte para entidade nova (sem id). O título já deve vir validado. */
    public Holiday toEntity() {
        Holiday holiday = new Holiday();
        holiday.setDate(date);
        holiday.setTitle(title.trim());
        holiday.setType(type);
        holiday.setUntilTime(until);
        return holiday;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public HolidayType getType() {
        return type;
    }

    public void setType(HolidayType type) {
        this.type = type;
    }

    public LocalTime getUntil() {
        return until;
    }

    public void setUntil(LocalTime until) {
        this.until = until;
    }
}
