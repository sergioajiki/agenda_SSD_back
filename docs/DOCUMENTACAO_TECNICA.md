# Agenda SSD — Backend: documentação técnica

Complementa o [README](../README.md) (que cobre como rodar, endpoints e regras de negócio) com **como as coisas funcionam por dentro e por quê**. Front-end correspondente: [`agenda_ssd_front/docs/DOCUMENTACAO_TECNICA.md`](../../agenda_ssd_front/docs/DOCUMENTACAO_TECNICA.md).

Atualizado em 08/12/2026 (versão 1.7.0: feriados — seção 9).

---

## 1. Visão geral

- **Spring Boot 3.5.4 / Java 21**, API REST **stateless** (sem sessão HTTP nem cookie).
- **H2 em modo arquivo** (`./data/agendadb.mv.db`) — é o único banco, sem servidor de banco separado. O schema é criado/ajustado por `spring.jpa.hibernate.ddl-auto=update` (sem Flyway/Liquibase).
- Hospedagem: um notebook dedicado na rede local, com o front-end (Next.js) na mesma máquina. Ver o runbook de hospedagem.

```
Navegador (agenda / painel)  ──┐
                               ├──►  Spring Boot :8080  ──►  H2 (data/agendadb.mv.db)
TV / monitor (/display)      ──┘          │
                                          └──► backups/ (BACKUP TO, semanal)
```

### Perfis

| Perfil | Ativação | Diferenças |
|---|---|---|
| `dev` | padrão (`spring.profiles.default=dev`) | console H2 aberto, log SQL verboso, `JWT_SECRET`/`CORS_ALLOWED_ORIGINS` com fallback fixo |
| `prod` | `SPRING_PROFILES_ACTIVE=prod` | console H2 fechado, log discreto, sem fallback de segredo/CORS |
| `test` | só nos testes (`maven-surefire-plugin` no `pom.xml` + `@ActiveProfiles("test")`) | H2 **em memória** criado do zero, sem `data.sql`, sem backup agendado (`backup.cron=-`), segredo e CORS fixos (`src/test/resources/application-test.properties`) |

**`data.sql`:** o perfil `prod` define `spring.sql.init.mode=never` (desde a 1.3.0; antes estava só no notebook). O perfil `dev` não define. No padrão do Spring Boot (`embedded`), o script só roda em banco em memória — com `jdbc:h2:file:` ele **não** roda (um banco novo sobe sem os usuários do seed). Se alguém definir `spring.sql.init.mode=always`, ele passa a rodar no banco real, que mistura dados reais com seed de dev: não fazer isso.

---

## 2. Modelo de dados

| Tabela | Entidade | Observações |
|---|---|---|
| `users` | `User` | `role` (`USER`/`ADMIN`), `enabled`, `mustChangePassword`, senha em bcrypt |
| `meetings` | `Meeting` | local (`MeetingRoom`: sala física ou `ONLINE`), data, início/fim, dono (`hostUser`) |
| `log` | `LogUpdate` | auditoria de criação/edição/exclusão de reunião. `updated_by` é **quem fez a ação** (o usuário do token): desde a 1.6.0 também na edição e na exclusão, que até a 1.5.0 gravavam o dono da reunião — um ADMIN alterando a reunião de outra pessoa ficava registrado como se fosse ela. `MeetingService.verificarPermissao` devolve esse usuário para o `registerLog`. Desde a 1.7.0 também registra os feriados (`action = HOLIDAYS`, seção 9). |
| `display_settings` | `DisplaySettings` | **linha única** (`id = 1`): carrossel e configuração do banner |
| `holiday` | `Holiday` | feriados e pontos facultativos, **um por data** (desde 1.7.0, seção 9) |
| `display_banner` | `DisplayBanner` | **linha única** (`id = 1`): a imagem do banner |

### `display_settings`

| Coluna | Tipo | Padrão | Faixa |
|---|---|---|---|
| `seconds_per_card` | double | 6.0 | 2–15 |
| `mode` | ENUM | `MARQUEE` | `MARQUEE`, `PAGED` |
| `banner_enabled` | boolean | `false` | só `true` com imagem enviada |
| `banner_duration_seconds` | int | 15 | 5–60 |
| `banner_interval_minutes` | int | 2 | 1–30 |
| `banner_size` | varchar(20) | `FULL` | `FULL`, `QUARTER`, `NINTH`, `SIXTEENTH` |
| `banner_position` | varchar(20) | `BOTTOM_RIGHT` | `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT` |
| `banner_effect` | varchar(20) | `FADE` | `FADE`, `SLIDE_UP` |

A linha nasce sozinha na primeira leitura (`createDefaultSettings`). Colunas acrescentadas depois que a linha já existia chegam `null` pelo `ddl-auto=update`; `DisplaySettingsService.applyDefaults` trata `null` como o valor padrão, então nenhuma migração manual é necessária.

### `display_banner`

| Coluna | Conteúdo |
|---|---|
| `content` | bytes do arquivo, sem alteração (`@Lob`, até 1 MB) |
| `content_type` | `image/png` ou `image/jpeg` |
| `width`, `height` | dimensões lidas do cabeçalho |
| `version` | momento do upload (epoch ms) |

**Por que no banco e não numa pasta:** o backup (`BACKUP TO`) copia só o banco — com a imagem lá dentro, ela entra no backup e na restauração sem nada a mais. **Por que numa tabela separada:** a TV consulta `GET /api/display-settings` a cada 30 s; com a imagem na mesma linha, cada consulta carregaria até 1 MB. A configuração devolve só `bannerVersion`, obtida por uma consulta que lê apenas a coluna `version` (`DisplayBannerRepository.findVersionById`).

### ENUM nativo do H2 — cuidado

O Hibernate 6 cria colunas `@Enumerated(EnumType.STRING)` como `ENUM('A','B')` no H2, e o `ddl-auto=update` **não acrescenta valores** a um ENUM existente — gravar um valor novo daria erro numa base já criada. Por isso `bannerSize`, `bannerPosition` e `bannerEffect` usam:

```java
@Enumerated(EnumType.STRING)
@JdbcTypeCode(SqlTypes.VARCHAR)
@Column(length = 20)
```

Com esse mapeamento, o próprio `ddl-auto=update` converte uma coluna que já era ENUM (`alter column ... set data type varchar(20)`), mantendo os valores gravados. `mode` e `users.role` continuam ENUM: um valor novo nelas pede o mesmo ajuste.

### Local da reunião (`MeetingRoom`) e reunião online

`meetings.meeting_room` **não** tem esse problema. Ela é gravada como texto pelo `MeetingRoomConverter`, usando o rótulo (ex.: `"SALA WEB"`) para bater com os dados antigos, de quando o campo era String livre. Acrescentar um valor ao enum não exige migração.

| Valor | Rótulo gravado/JSON | `occupiesRoom()` |
|---|---|---|
| `APOIO` | `APOIO` | `true` |
| `CIEGES` | `CIEGES` | `true` |
| `SALA_WEB` | `SALA WEB` | `true`: é uma sala **física** equipada para videochamada |
| `ONLINE` | `ONLINE` | `false`: reunião pela internet, cada um do seu lugar (desde 27/11/2026) |

- `ONLINE` fica no mesmo enum de propósito. `meeting_room` e `log.meeting_room` são `NOT NULL`, e o `ddl-auto=update` não remove essa restrição. Um campo de tipo separado, com sala nula, exigiria `ALTER TABLE` manual no banco de produção.
- `MeetingService` (criação e edição) só faz a checagem de sobreposição quando `occupiesRoom()` é `true`. Várias reuniões online podem coincidir entre si e com qualquer sala.
- Editar uma reunião de `ONLINE` para uma sala passa a checar a sala escolhida. Editar de uma sala para `ONLINE` libera a sala.
- A reunião online guarda os mesmos campos de qualquer reunião (título, data, horário e dono), sem plataforma nem link. `GET /api/meeting` é público, então nada sensível deve entrar ali.
- Conflito responde **400** (`ScheduleOverlapException`: "Já existe uma reunião nesta sala e horário").

---

## 3. Segurança

### JWT

- `JwtService` assina com HMAC-SHA (`jwt.secret`), `sub` = e-mail, claim `role`, validade `jwt.expiration-ms` (900000 = 15 min).
- `JwtAuthenticationFilter` roda antes do filtro de login: lê `Authorization: Bearer`, carrega o usuário pelo e-mail e só autentica se o token for válido **e** o usuário estiver `enabled` — desativar alguém corta o acesso na próxima requisição, mesmo com token dentro da validade.
- **Token inválido/expirado não gera erro no filtro**: a requisição segue como anônima. Rotas públicas (ex.: `GET /api/meeting`) respondem normalmente; rotas protegidas caem no 401 do `SecurityConfig`.

### Rotas públicas (`SecurityConfig`)

`OPTIONS /**`, `POST /api/user/login`, `GET /api/meeting/**`, `GET /api/display-settings`, `GET /api/display-settings/banner`, `GET /api/holidays/**` (desde 1.7.0), `/api/health/**`, Swagger, `/error`, `/h2-console/**`. Todo o resto exige token; restrições por role ficam em `@PreAuthorize` nos controllers.

### Renovação de token (sessão por inatividade)

`POST /api/user/refresh-token` (autenticado — **não** é público):

1. Só passa com um token ainda válido (um token vencido não "ressuscita" a sessão).
2. `UserService.getActiveUserByEmail` recarrega o usuário e recusa desativado (401).
3. Gera um token novo com a validade completa e devolve o mesmo `LoginResponseDto` do login. A role é relida do banco, então uma troca de role passa a valer na renovação seguinte.

Quem decide **quando** renovar é o front (só enquanto há atividade do usuário). O limite de inatividade do front não deve passar de `jwt.expiration-ms`.

### Formato de erro

401 e 403 do Spring Security e todos os erros tratados em `GeneralControllerAdvice` devolvem o mesmo corpo (`Problem`): `{status, message, detail, errors}`, em UTF-8.

O login é exceção: responde **sem corpo** e **sempre 401** quando não entra — senha errada, usuário desativado ou e-mail não cadastrado —, para não revelar quais e-mails existem. Até a 1.6.0, e-mail não cadastrado dava 400, e pela diferença dava para descobrir os e-mails cadastrados (achado da etapa 2 dos testes, corrigido na 1.6.1; teste `ApiSecurityTest.unknownEmailLooksLikeWrongPassword`).

---

## 4. Tela de recepção e banner

### Configuração (`DisplaySettingsService`)

- `PUT /api/display-settings` exige `secondsPerCard` e `mode`. **Campos de banner ausentes (`null`) mantêm o valor atual** — o formulário do letreiro salva sem apagar a configuração do banner, e o botão "Pausar/Retomar" envia só `bannerEnabled`.
- Validações: velocidade 2–15 s, duração 5–60 s (teto pensado na queima de tela), intervalo 1–30 min, `bannerEnabled=true` só com imagem ("Envie uma imagem antes de ativar o banner.").
- `bannerVersion` é somente leitura (ignorado no PUT).
- `setBannerEnabled(boolean)` liga/desliga sem a checagem de imagem — usado pelo `DisplayBannerService`, que acabou de gravar ou apagar a imagem.

### Upload (`DisplayBannerService.upload`)

Ordem das validações (todas respondem 400 com mensagem em português):

| Checagem | Mensagem |
|---|---|
| sem arquivo / campo `file` ausente | "Selecione uma imagem para enviar." |
| acima de 1 MB | "A imagem passa de 1 MB." |
| primeiros bytes não são PNG (`89 50 4E 47`) nem JPG (`FF D8 FF`) | "Formato não aceito. Envie um arquivo PNG ou JPG." |
| cabeçalho ilegível | "Não foi possível ler a imagem. O arquivo pode estar corrompido." |
| mais de 8000 px num lado | "A imagem tem W x H px. O máximo é 8000 px de cada lado." |

- O formato vem dos **bytes**, não da extensão nem do tipo informado pelo navegador (os dois mudam com um renomear). SVG fica de fora de propósito (pode carregar script).
- As dimensões são lidas **só do cabeçalho** (`ImageReader`), sem decodificar a imagem: um PNG de 1 MB pode declarar dimensões gigantes e estourar a memória de quem decodificar — inclusive a TV.
- Grava na linha `id = 1` com `version = System.currentTimeMillis()`.
- **Primeira imagem liga o banner**; numa troca de imagem o estado fica como estava (pausado continua pausado). `DELETE` apaga a imagem e desliga o banner.

### Limites de upload

```properties
spring.servlet.multipart.max-file-size=1MB
spring.servlet.multipart.max-request-size=2MB
server.tomcat.max-swallow-size=10MB
```

Sem o `max-swallow-size`, um upload bem acima de 1 MB faz o Tomcat derrubar a conexão e o navegador só vê "erro de rede". Com ele, arquivos até 10 MB recebem o 400 com mensagem (`MaxUploadSizeExceededException` tratado no advice).

### Download e cache

`GET /api/display-settings/banner?v=<versão>`:

- `v` igual à versão atual → `Cache-Control: max-age=365d, public, immutable`. Imagem nova = versão nova = URL nova, então o cache permanente nunca mostra a imagem antiga.
- Sem `v` ou com versão antiga → `no-cache`.
- Sem imagem → 404.

---

## 5. Backup

`DatabaseBackupService` usa o comando nativo `BACKUP TO` do H2 (online, não bloqueia escrita). Três caminhos:

| Caminho | Gatilho | Destino | Limpeza |
|---|---|---|---|
| agendado | `backup.cron` (domingo 3h) | `backup.dir` (`./backups`) | mantém os últimos `backup.keep` (4) |
| avulso | `POST /api/backup` | `backup.dir` ou pasta informada | nunca apaga |
| download | `POST /api/backup/download` | pasta temporária, apagada depois | — |

A imagem do banner está no banco, então já vai em qualquer backup.

`latestBackup()` devolve o `.zip` mais recente de `backup.dir`, usado pela aba "Sobre". Backups em pasta customizada e downloads não entram.

### Versão e aba "Sobre" (desde 1.3.0, 01/12/2026)

- **A versão vem do `pom.xml`** (`<version>`), não mais de `spring.application.version`.
  - O `spring-boot-maven-plugin` gera `META-INF/build-info.properties` (goal `build-info`).
  - O `git-commit-id-maven-plugin` gera `git.properties` com o commit. Sem `.git`, o build não falha, só fica sem commit.
  - Rodando da IDE sem build-info, a versão aparece como "dev".
- **Mesmo número no front e no back**, um MAIOR.MENOR.CORREÇÃO por deploy.
- `GET /api/health` (público): devolve a versão do build-info e, desde 1.3.0, também `uptimeSeconds`. Os campos de memória (`freeMemory`, `totalMemory`, `maxMemory`) saíram em 1.3.0, porque a rota é pública e ninguém os usava.
- `GET /api/admin/about` (`AboutController` → `AboutService`, só ADMIN): versão, hora do build, commit, Java, início e tempo no ar, banco no ar e tamanho do `.mv.db`, total de reuniões e as que ainda vão acontecer, usuários ativos e último backup. Fica separado do health para não expor contagens nem dados de backup sem login.

---

## 6. Testes automatizados (desde 04/12/2026)

99 testes, `./mvnw test`. A lista de todos os testes, um a um, está em [`TESTES.md`](TESTES.md). Ela é gerada por `scripts/TestDocs.java`, um programa Java de arquivo único que lê os `@DisplayName` do código-fonte e conta cada caso dos parametrizados, e o CI confere se está em dia. Aqui, as decisões:

- **Três camadas:**
  - regras de negócio com Mockito, sem banco nem Spring (`MeetingServiceTest`, `UserServiceTest`, `HolidayServiceTest`, `UtilsTest`);
  - consultas contra o H2 de verdade com `@DataJpaTest`: a sobreposição de horário (`MeetingRepositoryTest`: horários encostados não conflitam, qualquer pedaço em comum conflita, a edição ignora a própria reunião) e as de feriados (`HolidayRepositoryTest`: apagar um ano não toca no 31/12 e no 01/01 vizinhos, data única);
  - API e segurança de ponta a ponta com `@SpringBootTest` + MockMvc + `@Transactional` (`ApiSecurityTest`): rotas públicas e protegidas, 403 de USER nas rotas de ADMIN, token malformado/vencido/de outro segredo, usuário desativado, renovação, formato de erro, log de quem excluiu (M1) e o login sempre 401.
- **Tokens nos testes** são gerados pelo próprio `JwtService` com o segredo do perfil `test`; os vencidos e os de outro segredo, com a biblioteca `jjwt` direto.
- **Banco isolado:** perfil `test` (seção 1). Antes de 04/12/2026 o `contextLoads()` abria o `./data/agendadb.mv.db` no perfil `dev`, podia alterá-lo e falhava com o backend rodando ("The file is locked").
- **Cobertura:** JaCoCo 0.8.16, relatório em `target/site/jacoco/index.html` a cada `./mvnw test` (67% das linhas em 04/12/2026). Só referência: não reprova o build por porcentagem.
- **CI:** `.github/workflows/ci.yml` roda `./mvnw -B test` a cada push na `main` e em pull requests (Java 21 Temurin, Ubuntu, cerca de 50 s) e guarda o relatório do JaCoCo como artefato. Usa `bash ./mvnw` porque o `mvnw` está no git sem permissão de execução.
- **Regra:** toda correção de defeito vem com um teste que falha sem ela (ex.: `unknownEmailLooksLikeWrongPassword`, login 1.6.1).

---

## 7. Operação

- **Antes do deploy, o commit precisa estar com ✓ no CI** (GitHub Actions, `.github/workflows/ci.yml`, desde 07/12/2026). O CI roda os testes a cada push; o notebook não precisa rodá-los de novo.
- **Build na máquina de hospedagem: `./mvnw clean package -DskipTests`.** Até 04/12/2026 isso era uma proteção: o `contextLoads()` subia no perfil `dev` contra o arquivo de banco real, e o `ddl-auto=update` podia alterá-lo (em 24/08 o arquivo mudou depois de um build e foi restaurado do backup). Desde então os testes usam o perfil `test`, com H2 em memória, e o `-DskipTests` só deixa o build mais rápido.
- **Banco e git:**
  - Até o commit `91da807` (27/10/2026), `data/agendadb.mv.db` era versionado. Esse commit o renomeou para `data/agendadbold.mv.db`. Para o git, isso **apaga** `data/agendadb.mv.db`, que no notebook é o banco de produção.
  - Desde 27/11/2026, o `.gitignore` ignora `data/agendadb.mv.db` e `data/agendadb.lock.db`.
  - No notebook, **antes de qualquer `git pull`**: parar o backend, copiar o banco para fora do repositório, fazer o pull e devolver a cópia. Se o pull reclamar do arquivo do banco, não forçar com `stash`, `checkout` ou `reset`.
  - Os `backups/*.zip` antigos continuam no repositório.
- **Sintoma de banco no caminho errado:** dados vazios e um `agendadb.mv.db` novo, de ~24 KB. O H2 cria um banco vazio quando não encontra o arquivo. Isso aconteceu no dev em 27/11/2026, depois do rename acima.
- **Mudanças de schema** acontecem sozinhas ao subir (`ddl-auto=update`): faça um backup antes de subir uma versão nova.
- Subir em produção: `SPRING_PROFILES_ACTIVE=prod` + `JWT_SECRET` + `CORS_ALLOWED_ORIGINS`.
- **Nome do jar:** fixo em `target/agenda_SSD_back.jar` (`<finalName>` no `pom.xml`, desde 01/12/2026), para o serviço `AgendaBackend` não precisar ser reconfigurado a cada versão. Até a 1.3.0 o nome levava a versão (`agenda_SSD_back-1.3.0.jar`). No primeiro deploy depois dessa mudança, rodar uma vez `nssm set AgendaBackend AppParameters "-jar target\agenda_SSD_back.jar"`.

### Testar sem tocar no banco de desenvolvimento

```bash
./mvnw -q spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081 \
  --spring.datasource.url=jdbc:h2:file:/caminho/scratch/testdb;MODE=LEGACY;AUTO_SERVER=TRUE"
```

Sobe uma segunda instância na porta 8081 com um banco descartável (`--jwt.expiration-ms=20000` ajuda a testar expiração). Num banco novo, o `data.sql` pode não criar usuários de teste — inserir via JDBC. O `spring-boot:run` deixa um processo java filho vivo ao ser interrompido: encerre-o pelo PID.

---

## 8. Configuração (`application.properties`)

| Propriedade | Valor | Para quê |
|---|---|---|
| `spring.datasource.url` | `jdbc:h2:file:./data/agendadb;...;MODE=LEGACY` | banco em arquivo |
| `spring.jpa.hibernate.ddl-auto` | `update` | schema automático |
| `jwt.expiration-ms` | `900000` | validade do token (= limite de inatividade) |
| `backup.cron` / `backup.dir` / `backup.keep` | `0 0 3 * * SUN` / `./backups` / `4` | backup agendado |
| `spring.servlet.multipart.*` | 1MB / 2MB | upload do banner |
| `server.tomcat.max-swallow-size` | `10MB` | 400 limpo em vez de conexão derrubada |
| `jwt.secret`, `cors.allowed-origins` | por perfil | `prod` exige as variáveis de ambiente |

---

## 9. Feriados (desde 1.7.0)

Feriados e pontos facultativos que a agenda, a tela de recepção e o relatório mostram. Não há regra de bloqueio: o back aceita reunião em feriado; quem avisa e pede confirmação é o formulário do front.

### Tabela `holiday`

| Coluna | Tipo | Observação |
|---|---|---|
| `id` | bigint | identidade |
| `holiday_date` | date, **único** | uma data tem no máximo um feriado (`date` é palavra do SQL, por isso o nome) |
| `title` | varchar(120) | como veio da planilha, ex.: "Quarta-feira de Cinzas (ponto facultativo até às 13h)" |
| `type` | varchar(20) | `NACIONAL`, `ESTADUAL`, `MUNICIPAL`, `FACULTATIVO` ou `FERIADO` (genérico, quando a planilha não diz). VARCHAR e não ENUM nativo, pelo motivo da seção 2 |
| `until_time` | time, nulo | meio expediente: expediente só até esse horário (ex.: 13:00); nulo = dia inteiro sem expediente |

Criada pelo `ddl-auto=update` na primeira subida da 1.7.0; não há script. Voltar para a 1.6.1 não exige mexer no banco: a versão antiga ignora a tabela.

### Rotas (`HolidayController`)

| Rota | Quem | Faz |
|---|---|---|
| `GET /api/holidays?from=&to=` | público | feriados do período (aaaa-mm-dd, inclusive), em ordem; até 400 dias |
| `GET /api/holidays/years` | público | anos gravados e quantos feriados cada um tem |
| `PUT /api/holidays/{ano}` | ADMIN | **troca o ano inteiro** pela lista do corpo (importação da planilha) e devolve `{year, total, added, changed, removed}`. Lista vazia apaga o ano |
| `POST /api/holidays/day` | ADMIN | inclui um dia (201); recusa data já ocupada |
| `PUT /api/holidays/day/{data}` | ADMIN | altera o feriado da data; a data do corpo pode ser outra (muda de dia), se estiver livre |
| `DELETE /api/holidays/day/{data}` | ADMIN | exclui o feriado da data (204) |

Os GETs são públicos porque a tela de recepção busca sem login. Nenhuma rota mexe em reuniões.

### Regras (`HolidayService`)

- **Troca do ano numa transação só:** valida tudo antes (ano 2000–2100, até 100 linhas, cada data dentro do ano do caminho e sem repetir, título de 1 a 120 caracteres, tipo presente, `until` entre 07:00 e 18:00). Qualquer problema → 400 `BusinessRuleException` com até 5 problemas listados, e nada é gravado.
- Depois: `deleteByDateBetween` (exclusão direta no banco), **`flush()`** e `saveAll`. Sem o `flush`, os inserts poderiam chegar antes da exclusão e colidir com o único da data.
- O resumo compara por data: só no arquivo = novo; sumiu = removido; mesma data com título, tipo ou horário diferente = alterado. Feriado que mudou de dia conta como 1 novo + 1 removido — juntar os dois como "movido" é só apresentação, no front.
- **Um dia por vez** (`addDay`, `updateDay`, `deleteDay`): mesmas regras de campo; data ocupada → 400 "Já existe feriado em dd/mm/aaaa: …"; data sem feriado → 400 "Não há feriado em dd/mm/aaaa".
- **Atividade:** cada operação grava um `LogUpdate` com `action = HOLIDAYS`, `meetingRoom = "Feriados"` (a coluna é NOT NULL) e `meetingId` nulo. O `changedFields` segue o `Map.toString()` das reuniões:
  - importação: `{ano=2027, total=22, novos=1, alterados=0, removidos=1}`;
  - um dia: `{operacao=alterou, data=28/10/2027, de=13/10/2027, titulo=Dia do Servidor Público}` — o título vai por último porque pode ter vírgulas; o front lê o resto da linha como título.
