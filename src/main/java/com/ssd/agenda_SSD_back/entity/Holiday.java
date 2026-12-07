package com.ssd.agenda_SSD_back.entity;

import com.ssd.agenda_SSD_back.enums.HolidayType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Um feriado (ou ponto facultativo) da agenda. Não há cadastro dia a dia: os
 * feriados chegam por planilha, importada no monitoramento, e cada importação
 * troca todos os feriados do ano (HolidayService.replaceYear). Uma data tem no
 * máximo um feriado.
 */
@Entity
@Table(name = "holiday")
public class Holiday {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "holiday_date", nullable = false, unique = true)
    private LocalDate date;

    @Column(nullable = false, length = 120)
    private String title;

    // Texto comum (VARCHAR), e não o ENUM nativo que o Hibernate cria no H2:
    // o ddl-auto=update não acrescenta valores a um ENUM já criado (mesmo
    // motivo do DisplaySettings.bannerSize).
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private HolidayType type;

    // null = dia inteiro sem expediente; 13:00 = expediente só até 13h.
    private LocalTime untilTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public LocalTime getUntilTime() {
        return untilTime;
    }

    public void setUntilTime(LocalTime untilTime) {
        this.untilTime = untilTime;
    }
}
