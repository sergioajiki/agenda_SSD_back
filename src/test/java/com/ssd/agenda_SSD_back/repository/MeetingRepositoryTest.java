package com.ssd.agenda_SSD_back.repository;

import com.ssd.agenda_SSD_back.entity.Meeting;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.MeetingRoom;
import com.ssd.agenda_SSD_back.enums.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A consulta de sobreposição de horário, direto no banco H2 (etapa 2 do
 * cronograma de testes). É ela que decide se uma sala está ocupada, tanto
 * no servidor quanto (com a mesma regra) no formulário do front.
 * Reunião existente: APOIO, 10/12/2026, 10:00–11:00.
 */
@DataJpaTest
@ActiveProfiles("test")
class MeetingRepositoryTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Autowired
    private TestEntityManager em;
    @Autowired
    private MeetingRepository repository;

    private Meeting existing;

    @BeforeEach
    void seed() {
        User host = new User();
        host.setName("Ana Souza");
        host.setEmail("ana@exemplo.local");
        host.setPassword("x");
        host.setRole(UserRole.USER);
        em.persist(host);

        existing = new Meeting();
        existing.setTitle("Reunião existente");
        existing.setMeetingDate(DAY);
        existing.setTimeStart(LocalTime.of(10, 0));
        existing.setTimeEnd(LocalTime.of(11, 0));
        existing.setMeetingRoom(MeetingRoom.APOIO);
        existing.setUpdateDate(LocalDateTime.now());
        existing.setHostUser(host);
        em.persistAndFlush(existing);
    }

    private boolean overlaps(MeetingRoom room, LocalDate day, String start, String end) {
        return repository.existOverlappingMeeting(day, room, LocalTime.parse(start), LocalTime.parse(end));
    }

    @Test
    @DisplayName("horários encostados não conflitam (09–10 e 11–12 ao lado de 10–11)")
    void adjacentDoNotOverlap() {
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "09:00", "10:00")).isFalse();
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "11:00", "12:00")).isFalse();
    }

    @Test
    @DisplayName("qualquer pedaço em comum conflita: começo, fim, dentro e por fora")
    void anyIntersectionOverlaps() {
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "09:30", "10:30")).isTrue();
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "10:30", "11:30")).isTrue();
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "10:15", "10:45")).isTrue();
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "09:00", "12:00")).isTrue();
        assertThat(overlaps(MeetingRoom.APOIO, DAY, "10:00", "11:00")).isTrue();
    }

    @Test
    @DisplayName("outra sala ou outro dia não conflita")
    void otherRoomOrDay() {
        assertThat(overlaps(MeetingRoom.CIEGES, DAY, "10:00", "11:00")).isFalse();
        assertThat(overlaps(MeetingRoom.SALA_WEB, DAY, "10:00", "11:00")).isFalse();
        assertThat(overlaps(MeetingRoom.APOIO, DAY.plusDays(1), "10:00", "11:00")).isFalse();
    }

    @Test
    @DisplayName("na edição, a própria reunião não conta como conflito; outra reunião conta")
    void excludingItself() {
        LocalTime s = LocalTime.of(10, 30), e = LocalTime.of(11, 30);
        assertThat(repository.existsOverlappingMeetingExcludingId(DAY, MeetingRoom.APOIO, s, e, existing.getId())).isFalse();
        assertThat(repository.existsOverlappingMeetingExcludingId(DAY, MeetingRoom.APOIO, s, e, existing.getId() + 1000)).isTrue();
        assertThat(repository.existsOverlappingMeetingExcludingId(DAY, MeetingRoom.APOIO, s, e, null)).isTrue();
    }
}
