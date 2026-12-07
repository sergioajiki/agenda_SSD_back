package com.ssd.agenda_SSD_back.enums;

/**
 * Tipo de um feriado importado da planilha (coluna "tipo"). FERIADO é o tipo
 * genérico, usado quando a planilha deixa a coluna vazia. FACULTATIVO é ponto
 * facultativo — de dia inteiro ou de meio expediente (Holiday.untilTime).
 */
public enum HolidayType {
    NACIONAL,
    ESTADUAL,
    MUNICIPAL,
    FACULTATIVO,
    FERIADO
}
