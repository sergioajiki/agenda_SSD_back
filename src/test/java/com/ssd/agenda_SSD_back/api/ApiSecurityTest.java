package com.ssd.agenda_SSD_back.api;

import com.ssd.agenda_SSD_back.entity.User;
import com.ssd.agenda_SSD_back.enums.UserRole;
import com.ssd.agenda_SSD_back.repository.UserRepository;
import com.ssd.agenda_SSD_back.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * API e segurança, de ponta a ponta dentro do servidor (etapa 2 do
 * cronograma de testes): requisições HTTP simuladas (MockMvc) passando pelo
 * filtro de token, pelo SecurityConfig, pelos @PreAuthorize e pelo banco H2
 * em memória do perfil "test". Cada teste roda numa transação desfeita no
 * fim, então os dados de um não aparecem no outro.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiSecurityTest {

    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwtService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private User admin;
    private User ana;
    private User carlos;

    @BeforeEach
    void seed() {
        admin = save("Administrador", "admin@exemplo.local", UserRole.ADMIN, true);
        ana = save("Ana Souza", "ana@exemplo.local", UserRole.USER, true);
        carlos = save("Carlos Lima", "carlos@exemplo.local", UserRole.USER, true);
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Rotas públicas e protegidas")
    class Routes {

        @Test
        @DisplayName("agenda, saúde e configuração da TV respondem sem login")
        void publicRoutes() throws Exception {
            mvc.perform(get("/api/meeting")).andExpect(status().isOk());
            mvc.perform(get("/api/health")).andExpect(status().isOk());
            mvc.perform(get("/api/display-settings")).andExpect(status().isOk());
        }

        @Test
        @DisplayName("sem token, criar reunião e ver logs dá 401 com a mensagem que o front mostra")
        void protectedWithoutToken() throws Exception {
            mvc.perform(post("/api/meeting").contentType(MediaType.APPLICATION_JSON).content(meetingJson("APOIO", "09:00", "10:00")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Autenticação necessária ou token inválido/expirado."));
            mvc.perform(get("/api/logs")).andExpect(status().isUnauthorized());
            mvc.perform(post("/api/user/refresh-token")).andExpect(status().isUnauthorized());
        }

        @ParameterizedTest
        @ValueSource(strings = {"/api/admin/about", "/api/logs", "/api/user", "/api/user/search?q=a"})
        @DisplayName("rotas só de ADMIN: usuário comum recebe 403")
        void adminOnlyRefusesUser(String path) throws Exception {
            mvc.perform(withToken(get(path), ana)).andExpect(status().isForbidden());
        }

        @ParameterizedTest
        @ValueSource(strings = {"/api/admin/about", "/api/logs", "/api/user"})
        @DisplayName("rotas só de ADMIN: ADMIN recebe 200")
        void adminOnlyAllowsAdmin(String path) throws Exception {
            mvc.perform(withToken(get(path), admin)).andExpect(status().isOk());
        }

        @Test
        @DisplayName("usuário comum não reativa nem desativa ninguém")
        void userCannotManageUsers() throws Exception {
            mvc.perform(withToken(post("/api/user/" + carlos.getId() + "/reactivate"), ana)).andExpect(status().isForbidden());
            mvc.perform(withToken(delete("/api/user/" + carlos.getId()), ana)).andExpect(status().isForbidden());
            mvc.perform(withToken(post("/api/user/" + carlos.getId() + "/reset-password"), ana)).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Token")
    class Tokens {

        @Test
        @DisplayName("token válido autentica")
        void validToken() throws Exception {
            mvc.perform(withToken(post("/api/user/refresh-token"), ana)).andExpect(status().isOk());
        }

        @Test
        @DisplayName("token malformado, vencido ou assinado com outro segredo: 401")
        void invalidTokens() throws Exception {
            String expired = Jwts.builder()
                    .subject(ana.getEmail()).claim("role", "USER")
                    .issuedAt(new Date(System.currentTimeMillis() - 3_600_000))
                    .expiration(new Date(System.currentTimeMillis() - 60_000))
                    .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                    .compact();
            String otherSecret = Jwts.builder()
                    .subject(ana.getEmail()).claim("role", "ADMIN")
                    .expiration(new Date(System.currentTimeMillis() + 600_000))
                    .signWith(Keys.hmacShaKeyFor("outro-segredo-outro-segredo-outro-segredo-1234".getBytes(StandardCharsets.UTF_8)))
                    .compact();

            for (String token : new String[]{"nao-e-um-token", expired, otherSecret}) {
                mvc.perform(post("/api/user/refresh-token").header("Authorization", "Bearer " + token))
                        .andExpect(status().isUnauthorized());
            }
        }

        @Test
        @DisplayName("usuário desativado é barrado mesmo com token dentro da validade")
        void disabledUserBlocked() throws Exception {
            String token = jwtService.generateToken(ana.getEmail(), "USER");
            ana.setEnabled(false);
            users.saveAndFlush(ana);

            mvc.perform(post("/api/user/refresh-token").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("token de usuário que não existe mais: 401")
        void unknownUserToken() throws Exception {
            String token = jwtService.generateToken("ninguem@exemplo.local", "ADMIN");
            mvc.perform(get("/api/logs").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("a renovação relê o perfil do banco: quem virou ADMIN recebe o perfil novo")
        void refreshRereadsRole() throws Exception {
            String token = jwtService.generateToken(ana.getEmail(), "USER");
            ana.setRole(UserRole.ADMIN);
            users.saveAndFlush(ana);

            mvc.perform(post("/api/user/refresh-token").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("ADMIN"))
                    .andExpect(jsonPath("$.token").isNotEmpty());
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Login")
    class Login {

        @Test
        @DisplayName("senha certa devolve token e perfil")
        void ok() throws Exception {
            mvc.perform(login(ana.getEmail(), "senha-123"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.role").value("USER"));
        }

        @Test
        @DisplayName("senha errada e usuário desativado: 401 sem corpo")
        void refused() throws Exception {
            mvc.perform(login(ana.getEmail(), "errada"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));

            ana.setEnabled(false);
            users.saveAndFlush(ana);
            mvc.perform(login(ana.getEmail(), "senha-123")).andExpect(status().isUnauthorized());
        }

        // Achado da etapa 2 (04/12/2026), corrigido na 1.6.1: antes, e-mail não
        // cadastrado devolvia 400 e senha errada 401 — pela diferença dava para
        // descobrir quais e-mails existem.
        @Test
        @DisplayName("e-mail não cadastrado responde igual a senha errada (não revela quais e-mails existem)")
        void unknownEmailLooksLikeWrongPassword() throws Exception {
            mvc.perform(login("nao-existe@exemplo.local", "qualquer"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string(""));
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Reuniões pela API")
    class Meetings {

        @Test
        @DisplayName("conflito de sala e permissão negada voltam 400 com a mensagem no campo detail")
        void errorsCarryDetail() throws Exception {
            mvc.perform(withToken(post("/api/meeting"), ana).contentType(MediaType.APPLICATION_JSON).content(meetingJson("APOIO", "09:00", "10:00")))
                    .andExpect(status().isCreated());

            mvc.perform(withToken(post("/api/meeting"), carlos).contentType(MediaType.APPLICATION_JSON).content(meetingJson("APOIO", "09:30", "10:30")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("sala e horário")));
        }

        @Test
        @DisplayName("M1 pela API: ADMIN exclui a reunião da Ana e o log mostra o ADMIN; outra pessoa não consegue excluir")
        void deleteFlowAndLog() throws Exception {
            String body = mvc.perform(withToken(post("/api/meeting"), ana).contentType(MediaType.APPLICATION_JSON).content(meetingJson("CIEGES", "14:00", "15:00")))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

            mvc.perform(withToken(delete("/api/meeting/" + id), carlos))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("Somente o criador")));

            mvc.perform(withToken(delete("/api/meeting/" + id), admin)).andExpect(status().isNoContent());

            mvc.perform(withToken(get("/api/logs"), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.action == 'DELETE')].updatedBy.name").value(hasItem("Administrador")))
                    .andExpect(jsonPath("$[?(@.action == 'DELETE')].updatedBy.name").value(not(hasItem("Ana Souza"))));
        }

        @Test
        @DisplayName("o dono é quem está logado, mesmo mandando o userId de outra pessoa")
        void ownerFromToken() throws Exception {
            String json = meetingJson("SALA WEB", "16:00", "17:00").replace("\"userId\":1", "\"userId\":" + carlos.getId());
            mvc.perform(withToken(post("/api/meeting"), ana).contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.userName").value("Ana Souza"));
        }
    }

    // ---------------------------------------------------------------------
    @Nested
    @DisplayName("Feriados pela API")
    class Holidays {

        private static final String YEAR_2027 = "["
                + "{\"date\":\"2027-02-10\",\"title\":\"Quarta-feira de Cinzas (ponto facultativo até às 13h)\",\"type\":\"FACULTATIVO\",\"until\":\"13:00\"},"
                + "{\"date\":\"2027-10-13\",\"title\":\"Dia do Servidor Público\",\"type\":\"FACULTATIVO\",\"until\":null}"
                + "]";

        @Test
        @DisplayName("lista de feriados e anos gravados respondem sem login")
        void publicReads() throws Exception {
            mvc.perform(get("/api/holidays").param("from", "2027-01-01").param("to", "2027-12-31")).andExpect(status().isOk());
            mvc.perform(get("/api/holidays/years")).andExpect(status().isOk());
        }

        @Test
        @DisplayName("importar feriados: sem token dá 401, usuário comum dá 403")
        void importNeedsAdmin() throws Exception {
            mvc.perform(importYear(2027, YEAR_2027)).andExpect(status().isUnauthorized());
            mvc.perform(withToken(importYear(2027, YEAR_2027), ana)).andExpect(status().isForbidden());
            mvc.perform(get("/api/holidays/years")).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        @DisplayName("ADMIN importa, a consulta pública mostra, e o feriado movido de 13/10 para 28/10 dá 1 novo e 1 removido")
        void adminImportsAndMoves() throws Exception {
            mvc.perform(withToken(importYear(2027, YEAR_2027), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.added").value(2));

            mvc.perform(withToken(importYear(2027, YEAR_2027.replace("2027-10-13", "2027-10-28")), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(2))
                    .andExpect(jsonPath("$.added").value(1))
                    .andExpect(jsonPath("$.changed").value(0))
                    .andExpect(jsonPath("$.removed").value(1));

            mvc.perform(get("/api/holidays").param("from", "2027-01-01").param("to", "2027-12-31"))
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].until").value("13:00"))
                    .andExpect(jsonPath("$[0].type").value("FACULTATIVO"))
                    .andExpect(jsonPath("$[1].date").value("2027-10-28"))
                    .andExpect(jsonPath("$[1].until").doesNotExist());
            mvc.perform(get("/api/holidays/years"))
                    .andExpect(jsonPath("$[0].year").value(2027))
                    .andExpect(jsonPath("$[0].count").value(2));
            mvc.perform(withToken(get("/api/logs"), admin))
                    .andExpect(jsonPath("$[*].action", hasItem("HOLIDAYS")));
        }

        @Test
        @DisplayName("importação com erro volta 400 com os problemas no detail e não grava nada")
        void invalidImportChangesNothing() throws Exception {
            mvc.perform(withToken(importYear(2027, YEAR_2027), admin)).andExpect(status().isOk());

            String bad = "[{\"date\":\"2026-12-25\",\"title\":\"Natal\",\"type\":\"NACIONAL\"}]";
            mvc.perform(withToken(importYear(2027, bad), admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("data fora de 2027")));

            mvc.perform(get("/api/holidays/years")).andExpect(jsonPath("$[0].count").value(2));
        }

        @Test
        @DisplayName("um dia por vez: sem token 401, usuário comum 403 em incluir, alterar e excluir")
        void singleDayNeedsAdmin() throws Exception {
            String day = "{\"date\":\"2027-03-20\",\"title\":\"Ponto facultativo\",\"type\":\"FACULTATIVO\"}";
            mvc.perform(post("/api/holidays/day").contentType(MediaType.APPLICATION_JSON).content(day)).andExpect(status().isUnauthorized());
            mvc.perform(withToken(post("/api/holidays/day").contentType(MediaType.APPLICATION_JSON).content(day), ana)).andExpect(status().isForbidden());
            mvc.perform(withToken(put("/api/holidays/day/2027-03-20").contentType(MediaType.APPLICATION_JSON).content(day), ana)).andExpect(status().isForbidden());
            mvc.perform(withToken(delete("/api/holidays/day/2027-03-20"), ana)).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("ADMIN inclui um dia sem apagar o resto do ano, muda o Dia do Servidor de data e exclui")
        void adminEditsSingleDays() throws Exception {
            mvc.perform(withToken(importYear(2027, YEAR_2027), admin)).andExpect(status().isOk());

            mvc.perform(withToken(post("/api/holidays/day").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"date\":\"2027-03-20\",\"title\":\"Ponto facultativo\",\"type\":\"FACULTATIVO\"}"), admin))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.date").value("2027-03-20"));
            mvc.perform(get("/api/holidays/years")).andExpect(jsonPath("$[0].count").value(3));

            mvc.perform(withToken(post("/api/holidays/day").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"date\":\"2027-03-20\",\"title\":\"De novo\",\"type\":\"FERIADO\"}"), admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Já existe feriado em 20/03/2027: Ponto facultativo"));

            mvc.perform(withToken(put("/api/holidays/day/2027-10-13").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"date\":\"2027-10-28\",\"title\":\"Dia do Servidor Público\",\"type\":\"FACULTATIVO\"}"), admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.date").value("2027-10-28"));

            mvc.perform(withToken(delete("/api/holidays/day/2027-03-20"), admin)).andExpect(status().isNoContent());
            mvc.perform(withToken(delete("/api/holidays/day/2027-03-20"), admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Não há feriado em 20/03/2027"));

            mvc.perform(get("/api/holidays").param("from", "2027-01-01").param("to", "2027-12-31"))
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[1].date").value("2027-10-28"));
        }

        private MockHttpServletRequestBuilder importYear(int year, String json) {
            return put("/api/holidays/" + year).contentType(MediaType.APPLICATION_JSON).content(json);
        }
    }

    // ---------------------------------------------------------------------
    private User save(String name, String email, UserRole role, boolean enabled) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setRole(role);
        u.setEnabled(enabled);
        u.setPassword(BCRYPT.encode("senha-123"));
        return users.saveAndFlush(u);
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, User user) {
        return request.header("Authorization", "Bearer " + jwtService.generateToken(user.getEmail(), user.getRole().name()));
    }

    private static MockHttpServletRequestBuilder login(String email, String password) {
        return post("/api/user/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    /** Reunião daqui a 7 dias (o DTO só aceita data de hoje em diante). */
    private static String meetingJson(String room, String start, String end) {
        String date = LocalDate.now().plusDays(7).toString();
        return "{\"title\":\"Reunião de teste\",\"meetingDate\":\"" + date + "\",\"timeStart\":\"" + start
                + "\",\"timeEnd\":\"" + end + "\",\"meetingRoom\":\"" + room + "\",\"userId\":1}";
    }
}
