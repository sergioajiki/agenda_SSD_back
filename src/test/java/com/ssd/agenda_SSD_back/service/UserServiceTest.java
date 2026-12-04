package com.ssd.agenda_SSD_back.service;

import com.ssd.agenda_SSD_back.dto.ChangePasswordDto;
import com.ssd.agenda_SSD_back.dto.SelfProfileUpdateDto;
import com.ssd.agenda_SSD_back.dto.UserCreatedDto;
import com.ssd.agenda_SSD_back.dto.UserUpdateDto;
import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.UserRole;
import com.ssd.agenda_SSD_back.exception.BusinessRuleException;
import com.ssd.agenda_SSD_back.exception.DuplicateEntryException;
import com.ssd.agenda_SSD_back.exception.InvalidEmailFormatException;
import com.ssd.agenda_SSD_back.exception.NotFoundException;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regras de usuário do UserService (etapa 1 do cronograma de testes).
 * Banco simulado com Mockito; as senhas usam o mesmo BCrypt do serviço.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService service;

    private final User admin = user(1L, "Administrador", "admin@exemplo.local", UserRole.ADMIN, "senha-admin");
    private final User ana = user(2L, "Ana Souza", "ana@exemplo.local", UserRole.USER, "senha-ana");

    @Nested
    @DisplayName("Cadastro")
    class Create {

        @Test
        @DisplayName("gera senha temporária de 10 caracteres, grava só o hash e exige troca no primeiro acesso")
        void createsWithTemporaryPassword() {
            User novo = user(null, "Carlos Lima", "carlos@exemplo.local", UserRole.USER, null);
            when(userRepository.findByEmail("carlos@exemplo.local")).thenReturn(Optional.empty());
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(3L);
                return u;
            });

            UserCreatedDto created = service.createUser(novo);

            assertThat(created.temporaryPassword()).hasSize(10);
            assertThat(novo.getPassword()).isNotEqualTo(created.temporaryPassword());
            assertThat(BCRYPT.matches(created.temporaryPassword(), novo.getPassword())).isTrue();
            assertThat(novo.isMustChangePassword()).isTrue();
            assertThat(created.id()).isEqualTo(3L);
        }

        @Test
        @DisplayName("recusa e-mail inválido e e-mail já cadastrado")
        void rejectsBadOrDuplicateEmail() {
            assertThatThrownBy(() -> service.createUser(user(null, "X", "sem-arroba", UserRole.USER, null)))
                    .isInstanceOf(InvalidEmailFormatException.class);

            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            assertThatThrownBy(() -> service.createUser(user(null, "Outra Ana", ana.getEmail(), UserRole.USER, null)))
                    .isInstanceOf(DuplicateEntryException.class);
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Edição pelo ADMIN")
    class Update {

        @Test
        @DisplayName("ninguém troca a própria role (o sistema nunca fica sem ADMIN)")
        void cannotChangeOwnRole() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

            assertThatThrownBy(() -> service.updateUser(1L, update(admin, UserRole.USER), admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);
            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("promove outra pessoa a ADMIN")
        void promotesSomeoneElse() {
            when(userRepository.findById(2L)).thenReturn(Optional.of(ana));
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

            User saved = service.updateUser(2L, update(ana, UserRole.ADMIN), admin.getEmail());

            assertThat(saved.getRole()).isEqualTo(UserRole.ADMIN);
        }

        @Test
        @DisplayName("e-mail de outra pessoa é recusado; manter o próprio e-mail é aceito")
        void emailMustBeUnique() {
            when(userRepository.findById(2L)).thenReturn(Optional.of(ana));
            when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));

            UserUpdateDto taken = update(ana, UserRole.USER);
            taken.setEmail(admin.getEmail());
            assertThatThrownBy(() -> service.updateUser(2L, taken, admin.getEmail()))
                    .isInstanceOf(DuplicateEntryException.class);
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Desativar, reativar e resetar senha")
    class Access {

        @Test
        @DisplayName("ninguém desativa a própria conta (o e-mail é comparado sem diferenciar maiúsculas)")
        void cannotDeactivateSelf() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

            assertThatThrownBy(() -> service.deactivateUser(1L, "ADMIN@Exemplo.Local"))
                    .isInstanceOf(BusinessRuleException.class);
            assertThat(admin.isEnabled()).isTrue();
        }

        @Test
        @DisplayName("desativa e reativa outra pessoa, sem apagar o cadastro")
        void deactivatesAndReactivates() {
            when(userRepository.findById(2L)).thenReturn(Optional.of(ana));

            service.deactivateUser(2L, admin.getEmail());
            assertThat(ana.isEnabled()).isFalse();

            service.reactivateUser(2L);
            assertThat(ana.isEnabled()).isTrue();
            verify(userRepository, never()).delete(any());
        }

        @Test
        @DisplayName("reset de senha: não vale para si mesmo; para outra pessoa gera senha nova e exige troca")
        void resetPassword() {
            when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
            assertThatThrownBy(() -> service.resetPassword(1L, admin.getEmail()))
                    .isInstanceOf(BusinessRuleException.class);

            when(userRepository.findById(2L)).thenReturn(Optional.of(ana));
            UserCreatedDto reset = service.resetPassword(2L, admin.getEmail());

            assertThat(BCRYPT.matches(reset.temporaryPassword(), ana.getPassword())).isTrue();
            assertThat(BCRYPT.matches("senha-ana", ana.getPassword())).isFalse();
            assertThat(ana.isMustChangePassword()).isTrue();
        }

        @Test
        @DisplayName("usuário inexistente: recusa")
        void notFound() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.reactivateUser(99L)).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Login e autoatendimento")
    class SelfService {

        @Test
        @DisplayName("login: senha certa entra; senha errada e usuário desativado não")
        void login() {
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));

            assertThat(service.login(ana.getEmail(), "senha-ana")).isSameAs(ana);
            assertThatThrownBy(() -> service.login(ana.getEmail(), "errada"))
                    .isInstanceOf(IllegalArgumentException.class);

            ana.setEnabled(false);
            assertThatThrownBy(() -> service.login(ana.getEmail(), "senha-ana"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.getActiveUserByEmail(ana.getEmail()))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("trocar a senha exige a atual e cumpre a troca obrigatória do primeiro acesso")
        void changePassword() {
            ana.setMustChangePassword(true);
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));

            ChangePasswordDto wrong = new ChangePasswordDto();
            wrong.setCurrentPassword("errada");
            wrong.setNewPassword("nova-senha-123");
            assertThatThrownBy(() -> service.changePassword(ana.getEmail(), wrong))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(ana.isMustChangePassword()).isTrue();

            ChangePasswordDto ok = new ChangePasswordDto();
            ok.setCurrentPassword("senha-ana");
            ok.setNewPassword("nova-senha-123");
            service.changePassword(ana.getEmail(), ok);

            assertThat(BCRYPT.matches("nova-senha-123", ana.getPassword())).isTrue();
            assertThat(ana.isMustChangePassword()).isFalse();
        }

        @Test
        @DisplayName("trocar o próprio e-mail exige a senha atual e não aceita e-mail de outra pessoa")
        void updateProfile() {
            when(userRepository.findByEmail(ana.getEmail())).thenReturn(Optional.of(ana));
            when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));

            SelfProfileUpdateDto dto = new SelfProfileUpdateDto();
            dto.setName("Ana Souza");
            dto.setEmail(admin.getEmail());
            dto.setCurrentPassword("senha-ana");

            assertThatThrownBy(() -> service.updateProfile(ana.getEmail(), dto))
                    .isInstanceOf(DuplicateEntryException.class);
            verify(userRepository, never()).save(any());
        }
    }

    // ---------------------------------------------------------------------
    private static User user(Long id, String name, String email, UserRole role, String rawPassword) {
        User u = new User();
        u.setId(id);
        u.setName(name);
        u.setEmail(email);
        u.setRole(role);
        if (rawPassword != null) u.setPassword(BCRYPT.encode(rawPassword));
        return u;
    }

    private static UserUpdateDto update(User from, UserRole role) {
        UserUpdateDto dto = new UserUpdateDto();
        dto.setName(from.getName());
        dto.setEmail(from.getEmail());
        dto.setMatricula(from.getMatricula());
        dto.setRole(role);
        return dto;
    }
}
