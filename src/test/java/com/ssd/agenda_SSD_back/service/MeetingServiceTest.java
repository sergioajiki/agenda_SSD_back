package com.ssd.agenda_SSD_back.service;

import com.ssd.agenda_SSD_back.dto.MeetingDto;
import com.ssd.agenda_SSD_back.entity.LogUpdate;
import com.ssd.agenda_SSD_back.entity.Meeting;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.MeetingRoom;
import com.ssd.agenda_SSD_back.enums.UserRole;
import com.ssd.agenda_SSD_back.exception.BusinessRuleException;
import com.ssd.agenda_SSD_back.exception.NotFoundException;
import com.ssd.agenda_SSD_back.exception.ScheduleOverlapException;
import com.ssd.agenda_SSD_back.repository.LogUpdateRepository;
import com.ssd.agenda_SSD_back.repository.MeetingRepository;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Regras de reunião do MeetingService (etapa 1 do cronograma de testes).
 * Banco simulado com Mockito: nenhum teste toca o H2.
 */
@ExtendWith(MockitoExtension.class)
class MeetingServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Mock
    private MeetingRepository meetingRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private LogUpdateRepository logUpdateRepository;

    @InjectMocks
    private MeetingService service;

    private final User ana = user(2L, "Ana Souza", "ana@exemplo.local", UserRole.USER);
    private final User carlos = user(3L, "Carlos Lima", "carlos@exemplo.local", UserRole.USER);
    private final User admin = user(1L, "Administrador", "admin@exemplo.local", UserRole.ADMIN);

    // ---------------------------------------------------------------------
    // Criação
    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Criar reunião")
    class Create {

        @Test
        @DisplayName("recusa início igual ou depois do fim, sem gravar nada")
        void rejectsInvertedTimes() {
            assertThatThrownBy(() -> service.saveMeeting(dto(MeetingRoom.APOIO, "10:00", "10:00"), ana.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);
            assertThatThrownBy(() -> service.saveMeeting(dto(MeetingRoom.APOIO, "11:00", "10:00"), ana.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);
            verifyNoInteractions(meetingRepository, logUpdateRepository);
        }

        @Test
        @DisplayName("o dono é quem está logado, mesmo que o corpo mande outro userId, e o log registra a criação")
        void ownerIsAuthenticatedUser() {
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.existOverlappingMeeting(any(), any(), any(), any())).thenReturn(false);
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> withId(inv.getArgument(0), 50L));

            MeetingDto body = dto(MeetingRoom.APOIO, "09:00", "10:00");
            body.setUserId(carlos.getId()); // tentativa de agendar em nome de outra pessoa

            Meeting saved = service.saveMeeting(body, ana.getEmail());

            assertThat(saved.getHostUser()).isSameAs(ana);
            LogUpdate log = capturedLog();
            assertThat(log.getAction()).isEqualTo("CREATE");
            assertThat(log.getUpdatedBy()).isSameAs(ana);
            assertThat(log.getMeetingId()).isEqualTo(50L);
        }

        @Test
        @DisplayName("sala física ocupada no horário: recusa e não grava nem registra log")
        void physicalRoomConflict() {
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.existOverlappingMeeting(eq(DAY), eq(MeetingRoom.CIEGES), any(), any())).thenReturn(true);

            assertThatThrownBy(() -> service.saveMeeting(dto(MeetingRoom.CIEGES, "09:00", "10:00"), ana.getEmail()))
                    .isInstanceOf(ScheduleOverlapException.class);
            verify(meetingRepository, never()).save(any());
            verifyNoInteractions(logUpdateRepository);
        }

        @Test
        @DisplayName("reunião online não consulta conflito: várias podem acontecer ao mesmo tempo")
        void onlineNeverConflicts() {
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> withId(inv.getArgument(0), 51L));

            service.saveMeeting(dto(MeetingRoom.ONLINE, "09:00", "10:00"), ana.getEmail());

            verify(meetingRepository, never()).existOverlappingMeeting(any(), any(), any(), any());
            verify(meetingRepository).save(any(Meeting.class));
        }

        @Test
        @DisplayName("usuário do token que não existe mais no banco: recusa")
        void unknownUser() {
            when(userRepository.findByEmail("sumiu@exemplo.local")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.saveMeeting(dto(MeetingRoom.APOIO, "09:00", "10:00"), "sumiu@exemplo.local"))
                    .isInstanceOf(NotFoundException.class);
            verify(meetingRepository, never()).save(any());
        }
    }

    // ---------------------------------------------------------------------
    // Edição
    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Editar reunião")
    class Update {

        @Test
        @DisplayName("M1: ADMIN editando a reunião de outra pessoa fica registrado como ADMIN no log, e o dono não muda")
        void adminEditIsLoggedAsAdmin() {
            Meeting existing = meeting(10L, ana, MeetingRoom.APOIO, "09:00", "10:00", "Reunião de equipe");
            when(meetingRepository.findById(10L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
            when(meetingRepository.existsOverlappingMeetingExcludingId(any(), any(), any(), any(), anyLong())).thenReturn(false);
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> inv.getArgument(0));

            MeetingDto body = dto(MeetingRoom.APOIO, "10:00", "11:00");
            body.setTitle("Reunião de equipe");
            Meeting updated = service.updateMeeting(10L, body, admin.getEmail());

            assertThat(updated.getHostUser()).isSameAs(ana);
            LogUpdate log = capturedLog();
            assertThat(log.getAction()).isEqualTo("UPDATE");
            assertThat(log.getUpdatedBy()).isSameAs(admin);
            assertThat(log.getChangedFields()).contains("timeStart=09:00 -> 10:00");
        }

        @Test
        @DisplayName("o próprio dono pode editar, e o log registra o dono")
        void ownerCanEdit() {
            Meeting existing = meeting(11L, ana, MeetingRoom.ONLINE, "09:00", "10:00", "Check-in");
            when(meetingRepository.findById(11L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> inv.getArgument(0));

            MeetingDto body = dto(MeetingRoom.ONLINE, "09:00", "10:00");
            body.setTitle("Check-in da equipe");
            service.updateMeeting(11L, body, ana.getEmail());

            LogUpdate log = capturedLog();
            assertThat(log.getUpdatedBy()).isSameAs(ana);
            assertThat(log.getChangedFields()).contains("title=Check-in -> Check-in da equipe");
        }

        @Test
        @DisplayName("outra pessoa sem ser ADMIN não edita, e nada é gravado")
        void otherUserCannotEdit() {
            Meeting existing = meeting(12L, ana, MeetingRoom.APOIO, "09:00", "10:00", "Reunião");
            when(meetingRepository.findById(12L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(carlos.getEmail())).thenReturn(Optional.of(carlos));

            assertThatThrownBy(() -> service.updateMeeting(12L, dto(MeetingRoom.APOIO, "09:00", "10:00"), carlos.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);
            verify(meetingRepository, never()).save(any());
            verifyNoInteractions(logUpdateRepository);
        }

        @Test
        @DisplayName("a checagem de conflito ignora a própria reunião (passa o id dela)")
        void conflictCheckExcludesItself() {
            Meeting existing = meeting(13L, ana, MeetingRoom.CIEGES, "09:00", "10:00", "Comitê");
            when(meetingRepository.findById(13L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.existsOverlappingMeetingExcludingId(any(), any(), any(), any(), anyLong())).thenReturn(false);
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> inv.getArgument(0));

            service.updateMeeting(13L, dto(MeetingRoom.CIEGES, "09:00", "10:30"), ana.getEmail());

            verify(meetingRepository).existsOverlappingMeetingExcludingId(
                    DAY, MeetingRoom.CIEGES, LocalTime.of(9, 0), LocalTime.of(10, 30), 13L);
        }

        @Test
        @DisplayName("trocar de Online para uma sala ocupada é recusado")
        void onlineToBusyRoom() {
            Meeting existing = meeting(14L, ana, MeetingRoom.ONLINE, "14:00", "15:00", "Alinhamento");
            when(meetingRepository.findById(14L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(meetingRepository.existsOverlappingMeetingExcludingId(eq(DAY), eq(MeetingRoom.SALA_WEB), any(), any(), eq(14L)))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.updateMeeting(14L, dto(MeetingRoom.SALA_WEB, "14:00", "15:00"), ana.getEmail()))
                    .isInstanceOf(ScheduleOverlapException.class);
            verify(meetingRepository, never()).save(any());
        }

        @Test
        @DisplayName("reunião inexistente: recusa")
        void notFound() {
            when(meetingRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateMeeting(99L, dto(MeetingRoom.APOIO, "09:00", "10:00"), ana.getEmail()))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    // ---------------------------------------------------------------------
    // Exclusão
    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Excluir reunião")
    class Delete {

        @Test
        @DisplayName("M1: ADMIN excluindo a reunião de outra pessoa fica registrado como ADMIN no log")
        void adminDeleteIsLoggedAsAdmin() {
            Meeting existing = meeting(20L, ana, MeetingRoom.APOIO, "09:00", "10:00", "Reunião");
            when(meetingRepository.findById(20L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));

            service.deleteMeeting(20L, admin.getEmail());

            verify(meetingRepository).delete(existing);
            LogUpdate log = capturedLog();
            assertThat(log.getAction()).isEqualTo("DELETE");
            assertThat(log.getUpdatedBy()).isSameAs(admin);
            assertThat(log.getMeetingId()).isEqualTo(20L);
        }

        @Test
        @DisplayName("outra pessoa sem ser ADMIN não exclui, e nada é registrado")
        void otherUserCannotDelete() {
            Meeting existing = meeting(21L, ana, MeetingRoom.APOIO, "09:00", "10:00", "Reunião");
            when(meetingRepository.findById(21L)).thenReturn(Optional.of(existing));
            when(userRepository.findByEmail(carlos.getEmail())).thenReturn(Optional.of(carlos));

            assertThatThrownBy(() -> service.deleteMeeting(21L, carlos.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);
            verify(meetingRepository, never()).delete(any());
            verifyNoInteractions(logUpdateRepository);
        }
    }

    // ---------------------------------------------------------------------
    // Apoio
    // ---------------------------------------------------------------------
    private LogUpdate capturedLog() {
        ArgumentCaptor<LogUpdate> captor = ArgumentCaptor.forClass(LogUpdate.class);
        verify(logUpdateRepository).save(captor.capture());
        return captor.getValue();
    }

    private static User user(Long id, String name, String email, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setName(name);
        u.setEmail(email);
        u.setRole(role);
        return u;
    }

    private static MeetingDto dto(MeetingRoom room, String start, String end) {
        MeetingDto d = new MeetingDto();
        d.setTitle("Reunião de teste");
        d.setMeetingDate(DAY);
        d.setTimeStart(LocalTime.parse(start));
        d.setTimeEnd(LocalTime.parse(end));
        d.setMeetingRoom(room);
        return d;
    }

    private static Meeting meeting(Long id, User host, MeetingRoom room, String start, String end, String title) {
        Meeting m = new Meeting();
        m.setId(id);
        m.setTitle(title);
        m.setMeetingDate(DAY);
        m.setTimeStart(LocalTime.parse(start));
        m.setTimeEnd(LocalTime.parse(end));
        m.setMeetingRoom(room);
        m.setHostUser(host);
        return m;
    }

    private static Meeting withId(Meeting m, Long id) {
        m.setId(id);
        return m;
    }
}
