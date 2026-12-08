# Agenda SSD — Backend

API REST da aplicação de agendamento de reuniões da **Superintendência de Saúde Digital (SSD)** — Governo do Estado de Mato Grosso do Sul. Gerencia usuários, reuniões (em três salas, Apoio, CIEGES e Sala Web, ou online, sem sala), o log de auditoria das alterações feitas em reuniões e a configuração da tela de recepção (incluindo a imagem do banner). Consumida pelo front-end em [`agenda_ssd_front`](../agenda_ssd_front).

Detalhes de arquitetura, fluxos e decisões de implementação: [`docs/DOCUMENTACAO_TECNICA.md`](docs/DOCUMENTACAO_TECNICA.md).

## Funcionalidades

- **Autenticação por JWT** — login emite um token (válido por 15 minutos) que precisa ser reenviado em `Authorization: Bearer <token>` em toda chamada autenticada. Consultar a agenda (`GET /api/meeting`) continua público, sem login — é exibida em vários lugares só pra consulta.
- **Sessão por inatividade** — enquanto o usuário está ativo, o front troca o token por um novo antes de vencer (`POST /api/user/refresh-token`, que exige um token ainda válido e recusa usuário desativado). Quem fica 15 minutos parado não renova e a sessão cai.
- **Cadastro de usuário restrito ao admin**, sem autoatendimento: o admin escolhe nome, email, matrícula (opcional) e role na criação. O sistema gera uma **senha temporária** (mostrada uma única vez pro admin copiar e repassar) e força a troca no primeiro login.
- **Gestão de acessos** (admin): listar, buscar, trocar role, desativar/reativar (sem apagar histórico) e resetar senha de qualquer usuário — com trava pra impedir que o admin mexa na própria conta por esses endpoints.
- **Autoatendimento de conta**: qualquer usuário logado troca o próprio nome/email/senha, sempre confirmando a senha atual.
- **Agendamento de reuniões**, com validação de horário (início antes do término) e bloqueio de sobreposição na mesma sala. Reuniões online não ocupam sala e podem coincidir. O dono é sempre resolvido a partir do usuário autenticado, nunca de um campo enviado pelo cliente.
- **Edição e exclusão de reunião**, restritas ao dono da reunião ou a usuários com role `ADMIN`.
- **Log de auditoria** de criação, edição e exclusão de reuniões (admin-only), consultável por reunião, por usuário ou por período.
- **Health check** (`/api/health`) com status da aplicação, uptime, memória e status do banco — público.
- **Configuração da tela de recepção** (`/api/display-settings`) — modo (letreiro contínuo ou carrossel paginado) e velocidade do carrossel de "próximos dias" exibido em `/display` no front-end, mais a configuração do banner. Leitura pública (a própria TV busca sem estar logada), troca restrita a `ADMIN`.
- **Banner da recepção** (`/api/display-settings/banner`) — uma imagem PNG ou JPG de até 1 MB, guardada **no próprio banco H2** (tabela `display_banner`, linha única), então entra no backup sem ajuste nenhum. O formato é conferido pelos primeiros bytes do arquivo (não pela extensão) e as dimensões pelo cabeçalho, com limite de 8000 px por lado. A TV baixa a imagem uma vez só, com cache permanente amarrado à versão (`?v=`). Configurável: exibir/pausar, tamanho (`FULL`, `QUARTER`, `NINTH`, `SIXTEENTH`), canto, efeito (`FADE`, `SLIDE_UP`), duração (5–60 s) e intervalo (1–30 min). Enviar a primeira imagem já liga o banner; remover a imagem desliga.
- **Feriados** (`/api/holidays`, desde 1.7.0) — feriados e pontos facultativos (inclusive meio expediente) que a agenda, a tela de recepção e o relatório mostram. O admin importa a lista do ano (troca o ano inteiro, numa transação) ou inclui, altera e exclui um dia só. Leitura pública; mudanças restritas a `ADMIN` e registradas no log. Não bloqueia reunião em feriado.
- **Backup automático do banco** — semanal (configurável via `backup.cron`), usando o comando nativo `BACKUP TO` do H2 (operação online, não bloqueia a aplicação nem exige parar nada). Mantém os últimos `backup.keep` backups agendados, apagando os mais antigos. Também dá pra pedir um **backup avulso** a qualquer momento via `POST /api/backup` (ADMIN), com uma pasta de destino opcional — não entra na limpeza automática.
- **Documentação interativa** via Swagger UI.

## Stack

- [Spring Boot 3.5.4](https://spring.io/projects/spring-boot) + Java 21
- Spring Data JPA + [H2](https://www.h2database.com/) em modo arquivo (persistente em `./data/agendadb.mv.db`)
- **Spring Security + JWT** ([jjwt](https://github.com/jwtk/jjwt) 0.13.0) — API stateless, sem sessão/cookie
- [springdoc-openapi](https://springdoc.org/) (Swagger UI)

## Como rodar localmente

Pré-requisito: JDK 21 instalado (o Maven Wrapper cuida do Maven em si).

1. Suba a aplicação:

   ```bash
   ./mvnw spring-boot:run
   ```

   Sem nenhuma variável de ambiente, sobe no perfil `dev` (ver [Perfis de ambiente](#perfis-de-ambiente) abaixo).

2. A API sobe em [http://localhost:8080](http://localhost:8080). O banco H2 é criado automaticamente em `./data/agendadb.mv.db` na primeira execução. O `data.sql` **não** roda num banco em arquivo (padrão `spring.sql.init.mode=embedded` do Spring Boot), então um banco novo nasce vazio, sem usuários.

3. Endpoints úteis em desenvolvimento:
   - Swagger UI: [http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)
   - Console H2: [http://localhost:8080/h2-console](http://localhost:8080/h2-console) (JDBC URL: `jdbc:h2:file:./data/agendadb`, usuário `sa`, sem senha) — só existe no perfil `dev`.

## Perfis de ambiente

| Arquivo | Quando é usado |
|---|---|
| `application.properties` | Sempre carregado — configurações comuns (datasource, JPA, tempo de expiração do token). |
| `application-dev.properties` | Ativo por padrão (`spring.profiles.default=dev`) quando nenhum perfil é especificado. Console H2 aberto, log SQL/bind params verboso, `JWT_SECRET`/`CORS_ALLOWED_ORIGINS` com fallback fixo pra rodar sem configurar nada. |
| `application-prod.properties` | Ativar explicitamente com `SPRING_PROFILES_ACTIVE=prod`. Console H2 fechado, log discreto, e **sem fallback** pra `JWT_SECRET`/`CORS_ALLOWED_ORIGINS` — a aplicação recusa subir se essas variáveis não estiverem definidas no ambiente. |

Pra rodar como em produção:

```bash
JWT_SECRET="um-segredo-forte-com-pelo-menos-32-bytes" \
CORS_ALLOWED_ORIGINS="https://dominio-do-front-em-producao" \
SPRING_PROFILES_ACTIVE=prod ./mvnw spring-boot:run
```

Sem essas duas variáveis, a subida falha de propósito (erro de placeholder não resolvido) — é melhor do que rodar em produção com o segredo de dev que está no repositório ou aceitando qualquer origem.

## Scripts (Maven Wrapper)

| Comando | O que faz |
|---|---|
| `./mvnw spring-boot:run` | Sobe a aplicação (perfil `dev` por padrão) |
| `./mvnw clean package` | Gera o `.jar` de produção em `target/` |
| `./mvnw clean package -DskipTests` | Gera o `.jar` sem rodar os testes (o roteiro de deploy do notebook usa este) |
| `./mvnw test` | Roda os testes |
| `java scripts/TestDocs.java` | Gera `docs/TESTES.md`, a lista de todos os testes (`--check` só confere) |

> **Testes isolados do banco (desde 04/12/2026):** todo teste roda no perfil `test` (`src/test/resources/application-test.properties`, ligado pelo `maven-surefire-plugin` no `pom.xml` e por `@ActiveProfiles("test")`), com H2 **em memória**, sem `data.sql` e sem backup agendado. Não abrem mais o `./data/agendadb.mv.db` — antes, o `contextLoads()` subia no perfil `dev` contra esse arquivo, podia alterar o banco real pelo `ddl-auto=update` e falhava com o backend rodando ("The file is locked"). O `-DskipTests` no notebook deixou de ser uma proteção e ficou só para o build ser mais rápido.
>
> **Testes no GitHub (CI, desde 07/12/2026):** `.github/workflows/ci.yml` roda `./mvnw test` a cada push na `main` e em cada pull request (Java 21, Ubuntu). O resultado aparece como ✓ ou ✗ ao lado do commit no GitHub e na aba **Actions**; o relatório de cobertura do JaCoCo fica para baixar na página da execução (artefato `jacoco`). Para rodar sem um push novo: aba Actions → CI → **Run workflow**.
>
> **Lista completa, teste por teste: [`docs/TESTES.md`](docs/TESTES.md).** É gerada a partir dos `@DisplayName` por `java scripts/TestDocs.java`, sem rodar os testes. Ela marca com 🐞 os testes que protegem um defeito já corrigido. O CI roda `java scripts/TestDocs.java --check` e dá ✗ se a lista não bater com os testes: ao criar, renomear ou apagar um teste, gere de novo e faça commit do arquivo junto. Toda classe de teste nova precisa de uma linha de descrição em `CLASS_INFO`, e todo teste de correção de defeito, de uma linha em `REGRESSIONS` (os dois no próprio `TestDocs.java`). Todo teste novo deve ter `@DisplayName` em português.
>
> **Regras:**
> 1. **Deploy só de commit com ✓.** Antes do `git pull` no notebook, confira que o commit que vai subir passou no CI (o build lá continua com `-DskipTests`, porque o teste já rodou no GitHub).
> 2. **Toda correção de defeito vem com um teste** que falha sem a correção e passa com ela — como o `unknownEmailLooksLikeWrongPassword` (login 1.6.1) e o teste do log mostrando quem excluiu (M1).
>
> Cronograma de implantação dos testes: runbook “Testes Automatizados: Cronograma”.

## Endpoints da API

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `POST` | `/api/user/login` | Autentica por email/senha, retorna `{id, name, email, role, token, mustChangePassword}` | Público |
| `POST` | `/api/user/refresh-token` | Troca um token ainda válido por um novo, com validade completa (mesma resposta do login) | Autenticado |
| `POST` | `/api/user` | Cadastra usuário (`name`, `email`, `matricula?`, `role`); gera senha temporária | ADMIN |
| `GET` | `/api/user` | Lista todos os usuários | ADMIN |
| `GET` | `/api/user/search?q=` | Busca usuário por nome ou email | ADMIN |
| `PUT` | `/api/user/{id}` | Atualiza dados/role de um usuário | ADMIN |
| `DELETE` | `/api/user/{id}` | Desativa um usuário (não apaga — preserva histórico) | ADMIN |
| `POST` | `/api/user/{id}/reactivate` | Reativa um usuário desativado | ADMIN |
| `POST` | `/api/user/{id}/reset-password` | Gera nova senha temporária pro usuário | ADMIN |
| `PUT` | `/api/user/me` | Atualiza o próprio nome/email (exige senha atual) | Autenticado |
| `PUT` | `/api/user/me/password` | Troca a própria senha (exige senha atual) | Autenticado |
| `GET` | `/api/meeting` | Lista todas as reuniões | Público |
| `GET` | `/api/meeting/{id}` | Busca uma reunião pelo ID | Público |
| `POST` | `/api/meeting` | Cadastra uma reunião (dono = usuário autenticado) | Autenticado |
| `PUT` | `/api/meeting/{id}` | Atualiza uma reunião | Dono ou ADMIN |
| `DELETE` | `/api/meeting/{id}` | Remove uma reunião | Dono ou ADMIN |
| `GET` | `/api/logs`, `/api/logs/meeting/{id}`, `/api/logs/user/{id}`, `/api/logs/period` | Logs de auditoria | ADMIN |
| `GET` | `/api/health` | Status da aplicação e do banco | Público |
| `GET` | `/api/display-settings` | Lê a configuração da tela de recepção (carrossel + banner, com `bannerVersion`) | Público |
| `PUT` | `/api/display-settings` | Atualiza a configuração. Campos de banner ausentes (`null`) mantêm o valor atual | ADMIN |
| `POST` | `/api/display-settings/banner` | Envia a imagem do banner (multipart, campo `file`; PNG/JPG até 1 MB) | ADMIN |
| `GET` | `/api/display-settings/banner?v=` | Baixa a imagem do banner (404 se não houver). Com `v` = versão atual, cache permanente | Público |
| `DELETE` | `/api/display-settings/banner` | Remove a imagem e desliga o banner | ADMIN |
| `GET` | `/api/holidays?from=&to=` | Feriados do período (aaaa-mm-dd, até 400 dias), em ordem de data | Público |
| `GET` | `/api/holidays/years` | Anos gravados e quantos feriados cada um tem | Público |
| `PUT` | `/api/holidays/{ano}` | Troca todos os feriados do ano pela lista enviada (importação); lista vazia apaga o ano | ADMIN |
| `POST` | `/api/holidays/day` | Inclui um feriado | ADMIN |
| `PUT` | `/api/holidays/day/{data}` | Altera o feriado da data (pode mudar de dia) | ADMIN |
| `DELETE` | `/api/holidays/day/{data}` | Exclui o feriado da data | ADMIN |
| `POST` | `/api/backup` | Cria um backup avulso do banco agora, opcionalmente numa pasta customizada (`{"directory": "..."}`) | ADMIN |
| `POST` | `/api/backup/download` | Gera um backup e devolve o `.zip` pra download no navegador | ADMIN |

Detalhes de request/response de cada endpoint estão no Swagger UI.

## Regras de negócio

- Horário de início de uma reunião deve ser anterior ao horário de término.
- Não é permitido agendar duas reuniões na mesma sala com horários sobrepostos. Reuniões com local `ONLINE` não ocupam sala e ficam fora dessa checagem.
- Apenas o usuário dono da reunião (`hostUser`) ou um usuário com role `ADMIN` pode editar ou excluir uma reunião.
- Ninguém desativa a própria conta, troca a própria role ou reseta a própria senha pelos endpoints de admin — isso é o que garante que o sistema nunca fica sem nenhum `ADMIN`.
- Usuário desativado não consegue logar, e uma sessão já aberta perde acesso na próxima chamada (o filtro JWT reconsulta o status a cada requisição) — inclusive não consegue renovar o token.
- O banner só pode ser ligado com uma imagem enviada ("Envie uma imagem antes de ativar o banner."). Duração entre 5 e 60 s (teto pensado na queima de tela) e intervalo entre 1 e 30 min.

## Estrutura do projeto

```
src/main/java/com/ssd/agenda_SSD_back/
├─ controller/   # UserController, MeetingController, LogUpdateController, HealthController, DisplaySettingsController, BackupController
├─ service/      # UserService, MeetingService, LogUpdateService, DisplaySettingsService, DisplayBannerService, DatabaseBackupService
├─ repository/   # interfaces JpaRepository (User, Meeting, LogUpdate, DisplaySettings, DisplayBanner)
├─ entity/       # User, Meeting, LogUpdate, DisplaySettings, DisplayBanner
├─ dto/          # DTOs de request/response, com toEntity/fromEntity estáticos
├─ security/     # JwtService, JwtAuthenticationFilter, CustomUserDetailsService
├─ config/       # SecurityConfig (CORS, regras de autorização, tratamento de 401/403)
├─ converter/    # MeetingRoomConverter
├─ enums/        # UserRole, MeetingRoom, DisplayCarouselMode, DisplayBannerSize/Position/Effect
├─ exception/    # exceções de domínio (NotFoundException, ScheduleOverlapException, ...)
├─ advice/       # GeneralControllerAdvice — tratamento padronizado de erro
└─ util/         # EmailValidator, LogUtils, PasswordGenerator
```

## Estado atual / limitações conhecidas

- **Sem revogação de token**: o JWT é stateless — trocar a senha não invalida tokens já emitidos, que continuam válidos até expirar (15 min). Mitigado pela janela curta, não resolvido de verdade (exigiria uma blocklist). Com a renovação automática, uma sessão ativa pode seguir renovando depois de uma troca de senha; só a desativação do usuário corta a renovação.
- **ENUM nativo do H2**: o Hibernate cria colunas `@Enumerated(STRING)` como `ENUM('A','B')` no H2, e o `ddl-auto=update` não acrescenta valores novos. As opções do banner já são mapeadas como texto (`@JdbcTypeCode(SqlTypes.VARCHAR)`); `mode` (DisplayCarouselMode) e `role` (UserRole) ainda são ENUM — um valor novo nelas exige o mesmo ajuste.
- **`data/agendadb.mv.db` e `backups/*.zip` estão versionados no git**: um `git pull` na máquina de hospedagem pode tentar sobrescrever o banco real. Antes de um pull lá, copie o banco pra fora do repositório e devolva depois.
- **`data.sql` mistura dado real com seed de dev**: tem nomes/emails institucionais reais com hash bcrypt real, junto com usuários de teste. Precisa de atenção antes de apontar esse projeto pra um banco que não seja o de desenvolvimento local.
- **Testes automatizados (desde 04/12/2026, no GitHub Actions desde 07/12/2026)**: 67 testes, cobertura de linhas de 67% (`target/site/jacoco/index.html`, gerado pelo `./mvnw test`, só como referência).
  - Regras: `MeetingServiceTest`, `UserServiceTest`, `UtilsTest` (Mockito, sem banco).
  - Banco: `MeetingRepositoryTest` — a consulta de sobreposição (horários encostados não conflitam; qualquer pedaço em comum conflita; outra sala/dia não; a edição ignora a própria reunião).
  - API e segurança: `ApiSecurityTest` (MockMvc + H2) — rotas públicas e protegidas, 403 para usuário comum nas rotas de ADMIN, token malformado/vencido/de outro segredo, usuário desativado com token válido, renovação relendo o perfil, login, erros com `detail` e o log mostrando quem excluiu (M1).
  - **Achado corrigido na 1.6.1:** no login, e-mail não cadastrado devolvia **400** e senha errada **401**; pela diferença dava para descobrir quais e-mails existem. Agora é 401 nos dois casos (teste `unknownEmailLooksLikeWrongPassword`).
- **Sem migração de schema versionada** (Flyway/Liquibase): `ddl-auto=update` cria/ajusta tabelas automaticamente, o que não é ideal pra um ambiente de produção de verdade.
- Checagem de sobreposição de horário é check-then-act sem lock — pode falhar sob concorrência real.

---

Developed by S. Ajiki.
