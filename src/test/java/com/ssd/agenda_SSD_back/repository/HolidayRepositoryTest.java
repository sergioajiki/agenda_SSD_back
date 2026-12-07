package com.ssd.agenda_SSD_back.repository;

import com.ssd.agenda_SSD_back.entity.Holiday;
import com.ssd.agenda_SSD_back.enums.HolidayType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * As consultas de feriados direto no banco H2 (1.7.0). Feriados gravados:
 * 31/12/2026, 01/01/2027, 21/04/2027, 31/12/2027 e 01/01/2028 — as bordas
 * de ano, onde um erro de período apagaria o feriado do ano vizinho.
 */
@DataJpaTest
@ActiveProfiles("test")
class HolidayRepositoryTest {

    @Autowired
    private TestEntityManager em;
    @Autowired
    private HolidayRepository repository;

    @BeforeEach
    void seed() {
        persist("2026-12-31", "Véspera do Ano Novo", HolidayType.FACULTATIVO);
        persist("2027-04-21", "Tiradentes", HolidayType.NACIONAL);
        persist("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL);
        persist("2027-12-31", "Véspera do Ano Novo", HolidayType.FACULTATIVO);
        persist("2028-01-01", "Confraternização Universal", HolidayType.NACIONAL);
        em.flush();
    }

    @Test
    @DisplayName("busca por período inclui as duas pontas e vem em ordem de data")
    void findBetweenIsInclusiveAndOrdered() {
        List<Holiday> found = repository.findByDateBetweenOrderByDate(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31));

        assertThat(found).extracting(Holiday::getDate).containsExactly(
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 21), LocalDate.of(2027, 12, 31));
    }

    @Test
    @DisplayName("apagar 2027 preserva 31/12/2026 e 01/01/2028")
    void deleteYearKeepsNeighbours() {
        int deleted = repository.deleteByDateBetween(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31));
        em.clear();

        assertThat(deleted).isEqualTo(3);
        assertThat(repository.findAll()).extracting(Holiday::getDate)
                .containsExactlyInAnyOrder(LocalDate.of(2026, 12, 31), LocalDate.of(2028, 1, 1));
    }

    @Test
    @DisplayName("contagem por ano, do mais antigo ao mais novo")
    void countByYear() {
        List<Object[]> rows = repository.countByYear();

        assertThat(rows).hasSize(3);
        assertThat(rows).extracting(r -> ((Number) r[0]).intValue()).containsExactly(2026, 2027, 2028);
        assertThat(rows).extracting(r -> ((Number) r[1]).longValue()).containsExactly(1L, 3L, 1L);
    }

    @Test
    @DisplayName("a data é única: um segundo feriado no mesmo dia é recusado pelo banco")
    void dateIsUnique() {
        Holiday again = holiday("2027-04-21", "Outro", HolidayType.FERIADO);

        assertThatThrownBy(() -> repository.saveAndFlush(again)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void persist(String date, String title, HolidayType type) {
        em.persist(holiday(date, title, type));
    }

    private static Holiday holiday(String date, String title, HolidayType type) {
        Holiday h = new Holiday();
        h.setDate(LocalDate.parse(date));
        h.setTitle(title);
        h.setType(type);
        return h;
    }
}
