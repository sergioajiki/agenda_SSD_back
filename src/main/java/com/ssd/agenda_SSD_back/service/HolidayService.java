package com.ssd.agenda_SSD_back.service;

import com.ssd.agenda_SSD_back.dto.HolidayDto;
import com.ssd.agenda_SSD_back.dto.HolidayImportResultDto;
import com.ssd.agenda_SSD_back.dto.HolidayYearDto;
import com.ssd.agenda_SSD_back.entity.Holiday;
import com.ssd.agenda_SSD_back.entity.LogUpdate;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.exception.BusinessRuleException;
import com.ssd.agenda_SSD_back.exception.NotFoundException;
import com.ssd.agenda_SSD_back.repository.HolidayRepository;
import com.ssd.agenda_SSD_back.repository.LogUpdateRepository;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Feriados da agenda. Não há cadastro dia a dia: o ADMIN importa uma planilha
 * no monitoramento e cada ano presente nela é trocado inteiro aqui
 * (replaceYear). O front já valida o arquivo e mostra a prévia; as regras são
 * conferidas de novo aqui porque é o back que garante o banco.
 */
@Service
public class HolidayService {
    /** Ação gravada na Atividade (tabela log) a cada importação. */
    public static final String LOG_ACTION = "HOLIDAYS";
    /** A coluna meeting_room do log é NOT NULL; para feriados vai este texto. */
    public static final String LOG_ROOM = "Feriados";

    static final int MIN_YEAR = 2000;
    static final int MAX_YEAR = 2100;
    static final int MAX_ITEMS = 100;
    static final int MAX_TITLE = 120;
    static final long MAX_RANGE_DAYS = 400;
    static final LocalTime EARLIEST_UNTIL = LocalTime.of(7, 0);
    static final LocalTime LATEST_UNTIL = LocalTime.of(18, 0);
    /** Quantos problemas a mensagem de erro lista, no máximo. */
    private static final int MAX_ERRORS_SHOWN = 5;
    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final HolidayRepository holidayRepository;
    private final UserRepository userRepository;
    private final LogUpdateRepository logUpdateRepository;

    public HolidayService(HolidayRepository holidayRepository,
                          UserRepository userRepository,
                          LogUpdateRepository logUpdateRepository) {
        this.holidayRepository = holidayRepository;
        this.userRepository = userRepository;
        this.logUpdateRepository = logUpdateRepository;
    }

    /** Feriados de from a to (inclusive), em ordem de data. Período de até 400 dias. */
    public List<HolidayDto> findBetween(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BusinessRuleException("Informe o período: from e to (aaaa-mm-dd)");
        }
        if (to.isBefore(from)) {
            throw new BusinessRuleException("O fim do período (to) é anterior ao início (from)");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessRuleException("Período longo demais: no máximo " + MAX_RANGE_DAYS + " dias");
        }
        return holidayRepository.findByDateBetweenOrderByDate(from, to).stream()
                .map(HolidayDto::fromEntity)
                .toList();
    }

    /** Anos que têm feriados gravados, com a quantidade de cada um. */
    public List<HolidayYearDto> findYears() {
        return holidayRepository.countByYear().stream()
                .map(row -> new HolidayYearDto(((Number) row[0]).intValue(), ((Number) row[1]).longValue()))
                .toList();
    }

    /**
     * Troca todos os feriados do ano pelos da lista, numa transação só: se
     * alguma linha for inválida, nada é gravado. Lista vazia apaga o ano.
     * Não mexe em reuniões.
     */
    @Transactional
    public HolidayImportResultDto replaceYear(int year, List<HolidayDto> items, String requestingUserEmail) {
        List<HolidayDto> list = items == null ? List.of() : items;
        validate(year, list);

        User user = userRepository.findByEmail(requestingUserEmail)
                .orElseThrow(() -> new NotFoundException("Usuário autenticado não encontrado: " + requestingUserEmail));

        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);

        Map<LocalDate, Holiday> before = new HashMap<>();
        for (Holiday h : holidayRepository.findByDateBetweenOrderByDate(from, to)) {
            before.put(h.getDate(), h);
        }
        HolidayImportResultDto result = diff(year, before, list);

        holidayRepository.deleteByDateBetween(from, to);
        // A exclusão em massa vai direto ao banco; o flush garante que ela
        // aconteça antes dos inserts, senão o unique da data colidiria.
        holidayRepository.flush();
        holidayRepository.saveAll(list.stream().map(HolidayDto::toEntity).toList());

        registerLog(result, user);
        return result;
    }

    private void validate(int year, List<HolidayDto> items) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new BusinessRuleException("Ano inválido: " + year);
        }
        if (items.size() > MAX_ITEMS) {
            throw new BusinessRuleException("No máximo " + MAX_ITEMS + " feriados por ano (vieram " + items.size() + ")");
        }

        List<String> errors = new ArrayList<>();
        Set<LocalDate> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            HolidayDto item = items.get(i);
            String where = "Item " + (i + 1);
            if (item == null) {
                errors.add(where + ": vazio");
                continue;
            }
            LocalDate date = item.getDate();
            if (date == null) {
                errors.add(where + ": sem data");
            } else {
                where = where + " (" + date.format(BR) + ")";
                if (date.getYear() != year) {
                    errors.add(where + ": data fora de " + year);
                }
                if (!seen.add(date)) {
                    errors.add(where + ": data repetida");
                }
            }
            String title = item.getTitle() == null ? "" : item.getTitle().trim();
            if (title.isEmpty()) {
                errors.add(where + ": sem nome");
            } else if (title.length() > MAX_TITLE) {
                errors.add(where + ": nome com mais de " + MAX_TITLE + " caracteres");
            }
            if (item.getType() == null) {
                errors.add(where + ": sem tipo");
            }
            LocalTime until = item.getUntil();
            if (until != null && (until.isBefore(EARLIEST_UNTIL) || until.isAfter(LATEST_UNTIL))) {
                errors.add(where + ": expediente até " + until + " fora do horário da agenda (07:00 a 18:00)");
            }
        }

        if (!errors.isEmpty()) {
            String shown = String.join("; ", errors.subList(0, Math.min(errors.size(), MAX_ERRORS_SHOWN)));
            String more = errors.size() > MAX_ERRORS_SHOWN ? " (e mais " + (errors.size() - MAX_ERRORS_SHOWN) + ")" : "";
            throw new BusinessRuleException("Feriados de " + year + " não gravados. " + shown + more);
        }
    }

    private static HolidayImportResultDto diff(int year, Map<LocalDate, Holiday> before, List<HolidayDto> items) {
        int added = 0;
        int changed = 0;
        Set<LocalDate> kept = new HashSet<>();
        for (HolidayDto item : items) {
            Holiday old = before.get(item.getDate());
            if (old == null) {
                added++;
                continue;
            }
            kept.add(item.getDate());
            boolean same = old.getTitle().equals(item.getTitle().trim())
                    && old.getType() == item.getType()
                    && Objects.equals(old.getUntilTime(), item.getUntil());
            if (!same) {
                changed++;
            }
        }
        int removed = before.size() - kept.size();
        return new HolidayImportResultDto(year, items.size(), added, changed, removed);
    }

    private void registerLog(HolidayImportResultDto result, User user) {
        // Mesmo formato do MeetingService (Map.toString()), lido pela Atividade.
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("ano", String.valueOf(result.year()));
        fields.put("total", String.valueOf(result.total()));
        fields.put("novos", String.valueOf(result.added()));
        fields.put("alterados", String.valueOf(result.changed()));
        fields.put("removidos", String.valueOf(result.removed()));

        LogUpdate log = new LogUpdate();
        log.setAction(LOG_ACTION);
        log.setChangedFields(fields.toString());
        log.setMeetingId(null);
        log.setMeetingRoom(LOG_ROOM);
        log.setUpdatedBy(user);
        log.setLogDateTime(LocalDateTime.now());
        logUpdateRepository.save(log);
    }
}
