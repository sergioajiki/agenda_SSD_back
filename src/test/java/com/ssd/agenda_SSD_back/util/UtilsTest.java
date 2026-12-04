package com.ssd.agenda_SSD_back.util;

import com.ssd.agenda_SSD_back.entity.Meeting;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.MeetingRoom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Utilitários sem dependência de Spring (etapa 1 do cronograma de testes). */
class UtilsTest {

    @Nested
    @DisplayName("EmailValidator")
    class Email {

        @ParameterizedTest
        @ValueSource(strings = {"ana@exemplo.local", "ana.souza@saude.ms.gov.br", "a_b+c@x.io"})
        @DisplayName("aceita e-mails comuns")
        void accepts(String email) {
            assertThat(EmailValidator.isValidEmail(email)).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "sem-arroba", "ana@", "@exemplo.com", "ana@exemplo", "ana souza@exemplo.com", "ana@@exemplo.com"})
        @DisplayName("recusa e-mails malformados")
        void rejects(String email) {
            assertThat(EmailValidator.isValidEmail(email)).isFalse();
        }

        @Test
        @DisplayName("recusa nulo sem lançar erro")
        void rejectsNull() {
            assertThat(EmailValidator.isValidEmail(null)).isFalse();
        }
    }

    @Nested
    @DisplayName("PasswordGenerator")
    class Password {

        @Test
        @DisplayName("gera 10 caracteres, sem os que se confundem (0 O 1 l I)")
        void lengthAndAlphabet() {
            for (int i = 0; i < 200; i++) {
                String senha = PasswordGenerator.generate();
                assertThat(senha).hasSize(10).matches("[A-Za-z2-9]{10}").doesNotContain("0", "O", "1", "l", "I");
            }
        }

        @Test
        @DisplayName("não repete senha em 500 gerações")
        void random() {
            Set<String> vistas = new HashSet<>();
            for (int i = 0; i < 500; i++) vistas.add(PasswordGenerator.generate());
            assertThat(vistas).hasSize(500);
        }
    }

    @Nested
    @DisplayName("LogUtils")
    class Changes {

        @Test
        @DisplayName("lista só o que mudou, no formato antes -> depois")
        void onlyChangedFields() {
            Meeting before = meeting("Painel", "09:00", MeetingRoom.APOIO, null);
            Meeting after = meeting("Painel de indicadores", "09:00", MeetingRoom.CIEGES, null);

            Map<String, String> changes = LogUtils.getChangeFields(before, after);

            assertThat(changes)
                    .containsEntry("title", "Painel -> Painel de indicadores")
                    .containsEntry("meetingRoom", "APOIO -> CIEGES")
                    .doesNotContainKeys("timeStart", "meetingDate", "id");
        }

        @Test
        @DisplayName("usuário aparece pelo nome, não pelo objeto")
        void userByName() {
            User ana = new User();
            ana.setName("Ana Souza");
            User carlos = new User();
            carlos.setName("Carlos Lima");

            Map<String, String> changes = LogUtils.getChangeFields(
                    meeting("Reunião", "09:00", MeetingRoom.APOIO, ana),
                    meeting("Reunião", "09:00", MeetingRoom.APOIO, carlos));

            assertThat(changes).containsEntry("hostUser", "Ana Souza -> Carlos Lima");
        }

        @Test
        @DisplayName("objetos de tipos diferentes ou nulos: erro")
        void rejectsMismatch() {
            assertThatThrownBy(() -> LogUtils.getChangeFields(new Meeting(), new User()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> LogUtils.getChangeFields(null, new Meeting()))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        private Meeting meeting(String title, String start, MeetingRoom room, User host) {
            Meeting m = new Meeting();
            m.setId(1L);
            m.setTitle(title);
            m.setMeetingDate(LocalDate.of(2026, 12, 10));
            m.setTimeStart(LocalTime.parse(start));
            m.setTimeEnd(LocalTime.parse("10:00"));
            m.setMeetingRoom(room);
            m.setHostUser(host);
            return m;
        }
    }
}
