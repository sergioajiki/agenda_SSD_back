package com.ssd.agenda_SSD_back.service;

import com.ssd.agenda_SSD_back.dto.HolidayDto;
import com.ssd.agenda_SSD_back.dto.HolidayImportResultDto;
import com.ssd.agenda_SSD_back.dto.HolidayYearDto;
import com.ssd.agenda_SSD_back.entity.Holiday;
import com.ssd.agenda_SSD_back.entity.LogUpdate;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.HolidayType;
import com.ssd.agenda_SSD_back.enums.UserRole;
import com.ssd.agenda_SSD_back.exception.BusinessRuleException;
import com.ssd.agenda_SSD_back.exception.NotFoundException;
import com.ssd.agenda_SSD_back.repository.HolidayRepository;
import com.ssd.agenda_SSD_back.repository.LogUpdateRepository;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Regras dos feriados no HolidayService (1.7.0): a troca de um ano inteiro
 * pela lista importada da planilha, o resumo do que mudou, as recusas e o
 * registro na Atividade. Banco simulado com Mockito: nenhum teste toca o H2.
 */
@ExtendWith(MockitoExtension.class)
class HolidayServiceTest {

    private static final LocalDate JAN_1 = LocalDate.of(2027, 1, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2027, 12, 31);

    @Mock
    private HolidayRepository holidayRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private LogUpdateRepository logUpdateRepository;

    @InjectMocks
    private HolidayService service;

    private final User admin = admin();

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Trocar os feriados de um ano")
    class ReplaceYear {

        @Test
        @DisplayName("apaga e grava só entre 01/01 e 31/12 do ano importado")
        void touchesOnlyTheYear() {
            storedIn2027();
            loggedInAsAdmin();

            service.replaceYear(2027, List.of(
                    dto("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),
                    dto("2027-02-10", "Quarta-feira de Cinzas (ponto facultativo até às 13h)", HolidayType.FACULTATIVO, "13:00")
            ), admin.getEmail());

            verify(holidayRepository).deleteByDateBetween(JAN_1, DEC_31);
            List<Holiday> saved = savedHolidays();
            assertThat(saved).extracting(Holiday::getDate)
                    .containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 10));
            assertThat(saved.get(1).getUntilTime()).isEqualTo(LocalTime.of(13, 0));
            assertThat(saved.get(0).getUntilTime()).isNull();
        }

        @Test
        @DisplayName("apaga antes de gravar, com flush entre os dois (senão a data única colidiria)")
        void deletesThenFlushesThenSaves() {
            storedIn2027(holiday("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null));
            loggedInAsAdmin();

            service.replaceYear(2027, List.of(dto("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null)), admin.getEmail());

            InOrder order = inOrder(holidayRepository);
            order.verify(holidayRepository).deleteByDateBetween(JAN_1, DEC_31);
            order.verify(holidayRepository).flush();
            order.verify(holidayRepository).saveAll(anyList());
        }

        @Test
        @DisplayName("Dia do Servidor de 13/10 para 28/10: 1 novo, 0 alterados, 1 removido")
        void movedHolidayIsAddedPlusRemoved() {
            storedIn2027(
                    holiday("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),
                    holiday("2027-10-13", "Dia do Servidor Público (antecipação do dia 28 de outubro)", HolidayType.FACULTATIVO, null));
            loggedInAsAdmin();

            HolidayImportResultDto result = service.replaceYear(2027, List.of(
                    dto("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),
                    dto("2027-10-28", "Dia do Servidor Público", HolidayType.FACULTATIVO, null)
            ), admin.getEmail());

            assertThat(result).isEqualTo(new HolidayImportResultDto(2027, 2, 1, 0, 1));
        }

        @Test
        @DisplayName("mesma data com outro título, tipo ou horário conta como alterada; igual não conta")
        void sameDateDifferentContentIsChanged() {
            storedIn2027(
                    holiday("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),
                    holiday("2027-02-08", "Carnaval", HolidayType.FACULTATIVO, null),
                    holiday("2027-02-10", "Quarta-feira de Cinzas", HolidayType.FACULTATIVO, LocalTime.of(14, 0)),
                    holiday("2027-04-21", "Tiradentes", HolidayType.NACIONAL, null));
            loggedInAsAdmin();

            HolidayImportResultDto result = service.replaceYear(2027, List.of(
                    dto("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),   // igual
                    dto("2027-02-08", "Carnaval", HolidayType.NACIONAL, null),                     // tipo
                    dto("2027-02-10", "Quarta-feira de Cinzas", HolidayType.FACULTATIVO, "13:00"), // horário
                    dto("2027-04-21", "Tiradentes (feriado nacional)", HolidayType.NACIONAL, null) // título
            ), admin.getEmail());

            assertThat(result).isEqualTo(new HolidayImportResultDto(2027, 4, 0, 3, 0));
        }

        @Test
        @DisplayName("espaços em volta do título são retirados e não contam como alteração")
        void titleIsTrimmed() {
            storedIn2027(holiday("2027-04-21", "Tiradentes", HolidayType.NACIONAL, null));
            loggedInAsAdmin();

            HolidayImportResultDto result = service.replaceYear(2027,
                    List.of(dto("2027-04-21", "  Tiradentes ", HolidayType.NACIONAL, null)), admin.getEmail());

            assertThat(result.changed()).isZero();
            assertThat(savedHolidays().get(0).getTitle()).isEqualTo("Tiradentes");
        }

        @Test
        @DisplayName("lista vazia apaga o ano")
        void emptyListClearsTheYear() {
            storedIn2027(
                    holiday("2027-01-01", "Confraternização Universal", HolidayType.NACIONAL, null),
                    holiday("2027-04-21", "Tiradentes", HolidayType.NACIONAL, null));
            loggedInAsAdmin();

            HolidayImportResultDto result = service.replaceYear(2027, List.of(), admin.getEmail());

            assertThat(result).isEqualTo(new HolidayImportResultDto(2027, 0, 0, 0, 2));
            verify(holidayRepository).deleteByDateBetween(JAN_1, DEC_31);
            assertThat(savedHolidays()).isEmpty();
        }

        @Test
        @DisplayName("registra na Atividade como HOLIDAYS, local \"Feriados\", com o ADMIN que importou e o resumo")
        void logsTheImport() {
            storedIn2027(holiday("2027-10-13", "Dia do Servidor Público", HolidayType.FACULTATIVO, null));
            loggedInAsAdmin();

            service.replaceYear(2027, List.of(dto("2027-10-28", "Dia do Servidor Público", HolidayType.FACULTATIVO, null)), admin.getEmail());

            ArgumentCaptor<LogUpdate> log = ArgumentCaptor.forClass(LogUpdate.class);
            verify(logUpdateRepository).save(log.capture());
            assertThat(log.getValue().getAction()).isEqualTo("HOLIDAYS");
            assertThat(log.getValue().getMeetingRoom()).isEqualTo("Feriados");
            assertThat(log.getValue().getMeetingId()).isNull();
            assertThat(log.getValue().getUpdatedBy()).isSameAs(admin);
            assertThat(log.getValue().getChangedFields())
                    .isEqualTo("{ano=2027, total=1, novos=1, alterados=0, removidos=1}");
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Recusas: nada é gravado")
    class Rejections {

        @Test
        @DisplayName("data de outro ano (PUT de 2027 com 25/12/2026)")
        void dateFromAnotherYear() {
            assertRejected(2027, List.of(dto("2026-12-25", "Natal", HolidayType.NACIONAL, null)),
                    "Item 1 (25/12/2026): data fora de 2027");
        }

        @Test
        @DisplayName("data repetida")
        void duplicatedDate() {
            assertRejected(2027, List.of(
                    dto("2027-04-21", "Tiradentes", HolidayType.NACIONAL, null),
                    dto("2027-04-21", "Tiradentes de novo", HolidayType.NACIONAL, null)
            ), "Item 2 (21/04/2027): data repetida");
        }

        @Test
        @DisplayName("sem data, sem nome, nome longo demais ou sem tipo")
        void missingFields() {
            assertRejected(2027, List.of(dto(null, "Sem data", HolidayType.NACIONAL, null)), "Item 1: sem data");
            assertRejected(2027, List.of(dto("2027-04-21", "   ", HolidayType.NACIONAL, null)), "sem nome");
            assertRejected(2027, List.of(dto("2027-04-21", "x".repeat(121), HolidayType.NACIONAL, null)), "mais de 120 caracteres");
            assertRejected(2027, List.of(dto("2027-04-21", "Tiradentes", null, null)), "sem tipo");
        }

        @Test
        @DisplayName("expediente fora do horário da agenda (antes de 07:00 ou depois de 18:00)")
        void untilOutsideAgendaHours() {
            assertRejected(2027, List.of(dto("2027-02-10", "Cinzas", HolidayType.FACULTATIVO, "06:00")), "fora do horário da agenda");
            assertRejected(2027, List.of(dto("2027-02-10", "Cinzas", HolidayType.FACULTATIVO, "18:30")), "fora do horário da agenda");
        }

        @Test
        @DisplayName("ano fora de 2000–2100 ou mais de 100 linhas")
        void yearAndSizeLimits() {
            assertRejected(1999, List.of(), "Ano inválido");
            List<HolidayDto> tooMany = new ArrayList<>();
            for (int i = 0; i < 101; i++) {
                tooMany.add(dto(JAN_1.plusDays(i).toString(), "Dia " + i, HolidayType.FACULTATIVO, null));
            }
            assertRejected(2027, tooMany, "No máximo 100");
        }

        @Test
        @DisplayName("a mensagem lista no máximo 5 problemas e diz quantos sobraram")
        void errorMessageIsCapped() {
            List<HolidayDto> bad = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                bad.add(dto("2027-03-0" + (i + 1), "", HolidayType.NACIONAL, null));
            }
            assertRejected(2027, bad, "(e mais 2)");
        }

        private void assertRejected(int year, List<HolidayDto> items, String expectedMessagePart) {
            assertThatThrownBy(() -> service.replaceYear(year, items, admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining(expectedMessagePart);
            verifyNoInteractions(holidayRepository, logUpdateRepository);
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Consultar")
    class Read {

        @Test
        @DisplayName("período invertido ou de mais de 400 dias é recusado")
        void rejectsBadPeriods() {
            assertThatThrownBy(() -> service.findBetween(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 1)))
                    .isInstanceOf(BusinessRuleException.class).hasMessageContaining("anterior ao início");
            assertThatThrownBy(() -> service.findBetween(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31)))
                    .isInstanceOf(BusinessRuleException.class).hasMessageContaining("400 dias");
            verifyNoInteractions(holidayRepository);
        }

        @Test
        @DisplayName("anos gravados vêm com a quantidade de feriados de cada um")
        void yearsWithCounts() {
            when(holidayRepository.countByYear()).thenReturn(List.of(new Object[]{2026, 17L}, new Object[]{2027, 22L}));

            assertThat(service.findYears()).containsExactly(new HolidayYearDto(2026, 17), new HolidayYearDto(2027, 22));
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Um dia por vez (incluir, alterar, excluir)")
    class SingleDay {

        private final LocalDate MAR_20 = LocalDate.of(2027, 3, 20);
        private final LocalDate OCT_13 = LocalDate.of(2027, 10, 13);
        private final LocalDate OCT_28 = LocalDate.of(2027, 10, 28);

        @Test
        @DisplayName("incluir grava só aquele dia, sem tocar no resto do ano, e registra na Atividade")
        void addOnlyThatDay() {
            loggedInAsAdmin();
            when(holidayRepository.findByDate(MAR_20)).thenReturn(Optional.empty());
            when(holidayRepository.save(any(Holiday.class))).thenAnswer(inv -> inv.getArgument(0));

            HolidayDto saved = service.addDay(dto("2027-03-20", " Ponto facultativo ", HolidayType.FACULTATIVO, null), admin.getEmail());

            assertThat(saved.getTitle()).isEqualTo("Ponto facultativo");
            verify(holidayRepository, never()).deleteByDateBetween(any(), any());
            assertThat(loggedFields()).isEqualTo("{operacao=incluiu, data=20/03/2027, titulo=Ponto facultativo}");
        }

        @Test
        @DisplayName("incluir numa data que já tem feriado é recusado, sem gravar")
        void addOnTakenDate() {
            when(holidayRepository.findByDate(OCT_13)).thenReturn(Optional.of(holiday("2027-10-13", "Dia do Servidor Público", HolidayType.FACULTATIVO, null)));

            assertThatThrownBy(() -> service.addDay(dto("2027-10-13", "Outro", HolidayType.FERIADO, null), admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Já existe feriado em 13/10/2027: Dia do Servidor Público");
            verify(holidayRepository, never()).save(any());
            verifyNoInteractions(logUpdateRepository);
        }

        @Test
        @DisplayName("incluir segue as regras da planilha (nome, tipo, horário 07:00–18:00)")
        void addValidates() {
            assertThatThrownBy(() -> service.addDay(dto("2027-03-20", " ", null, "06:00"), admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Feriado não gravado: sem nome; sem tipo; expediente até 06:00 fora do horário da agenda (07:00 a 18:00)");
            verifyNoInteractions(holidayRepository, logUpdateRepository);
        }

        @Test
        @DisplayName("alterar muda o feriado de dia (13/10 → 28/10) e o registro diz de onde veio")
        void updateMovesTheDay() {
            loggedInAsAdmin();
            Holiday stored = holiday("2027-10-13", "Dia do Servidor Público (antecipação)", HolidayType.FACULTATIVO, null);
            when(holidayRepository.findByDate(OCT_13)).thenReturn(Optional.of(stored));
            when(holidayRepository.findByDate(OCT_28)).thenReturn(Optional.empty());
            when(holidayRepository.save(any(Holiday.class))).thenAnswer(inv -> inv.getArgument(0));

            HolidayDto saved = service.updateDay(OCT_13, dto("2027-10-28", "Dia do Servidor Público", HolidayType.FACULTATIVO, null), admin.getEmail());

            assertThat(saved.getDate()).isEqualTo(OCT_28);
            assertThat(stored.getTitle()).isEqualTo("Dia do Servidor Público");
            assertThat(loggedFields()).isEqualTo("{operacao=alterou, data=28/10/2027, de=13/10/2027, titulo=Dia do Servidor Público}");
        }

        @Test
        @DisplayName("alterar para uma data que já tem outro feriado é recusado")
        void updateOntoTakenDate() {
            when(holidayRepository.findByDate(OCT_13)).thenReturn(Optional.of(holiday("2027-10-13", "Dia do Servidor Público", HolidayType.FACULTATIVO, null)));
            when(holidayRepository.findByDate(LocalDate.of(2027, 10, 12))).thenReturn(Optional.of(holiday("2027-10-12", "Nossa Senhora Aparecida", HolidayType.NACIONAL, null)));

            assertThatThrownBy(() -> service.updateDay(OCT_13, dto("2027-10-12", "Dia do Servidor Público", HolidayType.FACULTATIVO, null), admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Nossa Senhora Aparecida");
            verify(holidayRepository, never()).save(any());
        }

        @Test
        @DisplayName("alterar ou excluir uma data sem feriado avisa que não há feriado nela")
        void missingDay() {
            when(holidayRepository.findByDate(MAR_20)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateDay(MAR_20, dto("2027-03-20", "X", HolidayType.FERIADO, null), admin.getEmail()))
                    .isInstanceOf(NotFoundException.class).hasMessage("Não há feriado em 20/03/2027");
            assertThatThrownBy(() -> service.deleteDay(MAR_20, admin.getEmail()))
                    .isInstanceOf(NotFoundException.class).hasMessage("Não há feriado em 20/03/2027");
            verifyNoInteractions(logUpdateRepository);
        }

        @Test
        @DisplayName("excluir apaga só aquele dia e registra na Atividade")
        void deleteOnlyThatDay() {
            loggedInAsAdmin();
            Holiday stored = holiday("2027-10-13", "Dia do Servidor Público", HolidayType.FACULTATIVO, null);
            when(holidayRepository.findByDate(OCT_13)).thenReturn(Optional.of(stored));

            service.deleteDay(OCT_13, admin.getEmail());

            verify(holidayRepository).delete(stored);
            verify(holidayRepository, never()).deleteByDateBetween(any(), any());
            assertThat(loggedFields()).isEqualTo("{operacao=excluiu, data=13/10/2027, titulo=Dia do Servidor Público}");
        }

        private String loggedFields() {
            ArgumentCaptor<LogUpdate> log = ArgumentCaptor.forClass(LogUpdate.class);
            verify(logUpdateRepository).save(log.capture());
            assertThat(log.getValue().getAction()).isEqualTo("HOLIDAYS");
            assertThat(log.getValue().getUpdatedBy()).isSameAs(admin);
            return log.getValue().getChangedFields();
        }
    }

    // ---------------------------------------------------------------------
    private void storedIn2027(Holiday... holidays) {
        when(holidayRepository.findByDateBetweenOrderByDate(JAN_1, DEC_31)).thenReturn(List.of(holidays));
    }

    private void loggedInAsAdmin() {
        when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
    }

    @SuppressWarnings("unchecked")
    private List<Holiday> savedHolidays() {
        ArgumentCaptor<List<Holiday>> saved = ArgumentCaptor.forClass(List.class);
        verify(holidayRepository).saveAll(saved.capture());
        return saved.getValue();
    }

    private static HolidayDto dto(String date, String title, HolidayType type, String until) {
        return new HolidayDto(date == null ? null : LocalDate.parse(date), title, type,
                until == null ? null : LocalTime.parse(until));
    }

    private static Holiday holiday(String date, String title, HolidayType type, LocalTime until) {
        Holiday h = new Holiday();
        h.setDate(LocalDate.parse(date));
        h.setTitle(title);
        h.setType(type);
        h.setUntilTime(until);
        return h;
    }

    private static User admin() {
        User u = new User();
        u.setId(1L);
        u.setName("Administrador");
        u.setEmail("admin@exemplo.local");
        u.setRole(UserRole.ADMIN);
        return u;
    }
}
