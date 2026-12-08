# Testes do back — lista completa

> **Gerado automaticamente** por `java scripts/TestDocs.java` a partir dos `@DisplayName` dos testes. Não edite à mão: mude o teste (ou as descrições em `scripts/TestDocs.java`) e gere de novo. O CI roda `java scripts/TestDocs.java --check` e reprova o commit se esta lista não bater com os testes.

**99 testes** (86 métodos; os parametrizados contam um teste por caso, como no `./mvnw test`) em 8 classes. Rodar: `./mvnw test`. Como e por que os testes são feitos assim: `docs/DOCUMENTACAO_TECNICA.md`, seção 6.

🐞 = o teste protege a correção de um defeito real (regra: toda correção vem com um teste).

## Resumo

| Classe | Área | Testes |
|---|---|---:|
| [`AgendaSsdBackApplicationTests`](#agendassdbackapplicationtests) | Aplicação | 1 |
| [`ApiSecurityTest`](#apisecuritytest) | API e segurança | 27 |
| [`HolidayRepositoryTest`](#holidayrepositorytest) | Banco | 4 |
| [`MeetingRepositoryTest`](#meetingrepositorytest) | Banco | 4 |
| [`HolidayServiceTest`](#holidayservicetest) | Feriados (regras) | 22 |
| [`MeetingServiceTest`](#meetingservicetest) | Reuniões (regras) | 13 |
| [`UserServiceTest`](#userservicetest) | Usuários (regras) | 12 |
| [`UtilsTest`](#utilstest) | Utilitários | 16 |
| **Total** | | **99** |

## Defeitos corrigidos protegidos por teste

| Teste | Defeito |
|---|---|
| `MeetingServiceTest` › M1: ADMIN editando a reunião de outra pessoa fica registrado como ADMIN no log, e o dono não muda | M1, 1.6.0 — o ADMIN que editava a reunião de outra pessoa ficava registrado no log como se fosse o dono. |
| `MeetingServiceTest` › M1: ADMIN excluindo a reunião de outra pessoa fica registrado como ADMIN no log | M1, 1.6.0 — o mesmo na exclusão. |
| `ApiSecurityTest` › M1 pela API: ADMIN exclui a reunião da Ana e o log mostra o ADMIN; outra pessoa não consegue excluir | M1, 1.6.0 — o mesmo, conferido pela API. |
| `ApiSecurityTest` › e-mail não cadastrado responde igual a senha errada (não revela quais e-mails existem) | 1.6.1 (etapa 2 dos testes) — no login, e-mail não cadastrado dava 400 e senha errada 401: dava para descobrir quais e-mails existem. |

## AgendaSsdBackApplicationTests

A aplicação sobe inteira no perfil de teste (H2 em memória).

1. a aplicação sobe inteira (beans, segurança e banco) no perfil de teste

## ApiSecurityTest

Ponta a ponta pela API (MockMvc + H2): rotas públicas e protegidas, perfis, tokens, login, erros e log.

**Rotas públicas e protegidas**

1. agenda, saúde e configuração da TV respondem sem login
2. sem token, criar reunião e ver logs dá 401 com a mensagem que o front mostra
3. rotas só de ADMIN: usuário comum recebe 403 — 4 casos: `/api/admin/about`, `/api/logs`, `/api/user`, `/api/user/search?q=a`
4. rotas só de ADMIN: ADMIN recebe 200 — 3 casos: `/api/admin/about`, `/api/logs`, `/api/user`
5. usuário comum não reativa nem desativa ninguém

**Token**

6. token válido autentica
7. token malformado, vencido ou assinado com outro segredo: 401
8. usuário desativado é barrado mesmo com token dentro da validade
9. token de usuário que não existe mais: 401
10. a renovação relê o perfil do banco: quem virou ADMIN recebe o perfil novo

**Login**

11. senha certa devolve token e perfil
12. senha errada e usuário desativado: 401 sem corpo
13. e-mail não cadastrado responde igual a senha errada (não revela quais e-mails existem) 🐞

**Reuniões pela API**

14. conflito de sala e permissão negada voltam 400 com a mensagem no campo detail
15. M1 pela API: ADMIN exclui a reunião da Ana e o log mostra o ADMIN; outra pessoa não consegue excluir 🐞
16. o dono é quem está logado, mesmo mandando o userId de outra pessoa

**Feriados pela API**

17. lista de feriados e anos gravados respondem sem login
18. importar feriados: sem token dá 401, usuário comum dá 403
19. ADMIN importa, a consulta pública mostra, e o feriado movido de 13/10 para 28/10 dá 1 novo e 1 removido
20. importação com erro volta 400 com os problemas no detail e não grava nada
21. um dia por vez: sem token 401, usuário comum 403 em incluir, alterar e excluir
22. ADMIN inclui um dia sem apagar o resto do ano, muda o Dia do Servidor de data e exclui

## HolidayRepositoryTest

Consultas de feriados contra o H2 de verdade: período, apagar um ano sem tocar nos vizinhos, contagem por ano e data única (@DataJpaTest).

1. busca por período inclui as duas pontas e vem em ordem de data
2. apagar 2027 preserva 31/12/2026 e 01/01/2028
3. contagem por ano, do mais antigo ao mais novo
4. a data é única: um segundo feriado no mesmo dia é recusado pelo banco

## MeetingRepositoryTest

A consulta de sobreposição de horário contra o H2 de verdade (@DataJpaTest).

1. horários encostados não conflitam (09–10 e 11–12 ao lado de 10–11)
2. qualquer pedaço em comum conflita: começo, fim, dentro e por fora
3. outra sala ou outro dia não conflita
4. na edição, a própria reunião não conta como conflito; outra reunião conta

## HolidayServiceTest

Troca de um ano de feriados pela lista importada (resumo do que mudou, recusas sem gravar nada), incluir/alterar/excluir um dia só e o registro na Atividade (Mockito, sem banco).

**Trocar os feriados de um ano**

1. apaga e grava só entre 01/01 e 31/12 do ano importado
2. apaga antes de gravar, com flush entre os dois (senão a data única colidiria)
3. Dia do Servidor de 13/10 para 28/10: 1 novo, 0 alterados, 1 removido
4. mesma data com outro título, tipo ou horário conta como alterada; igual não conta
5. espaços em volta do título são retirados e não contam como alteração
6. lista vazia apaga o ano
7. registra na Atividade como HOLIDAYS, local "Feriados", com o ADMIN que importou e o resumo

**Recusas: nada é gravado**

8. data de outro ano (PUT de 2027 com 25/12/2026)
9. data repetida
10. sem data, sem nome, nome longo demais ou sem tipo
11. expediente fora do horário da agenda (antes de 07:00 ou depois de 18:00)
12. ano fora de 2000–2100 ou mais de 100 linhas
13. a mensagem lista no máximo 5 problemas e diz quantos sobraram

**Consultar**

14. período invertido ou de mais de 400 dias é recusado
15. anos gravados vêm com a quantidade de feriados de cada um

**Um dia por vez (incluir, alterar, excluir)**

16. incluir grava só aquele dia, sem tocar no resto do ano, e registra na Atividade
17. incluir numa data que já tem feriado é recusado, sem gravar
18. incluir segue as regras da planilha (nome, tipo, horário 07:00–18:00)
19. alterar muda o feriado de dia (13/10 → 28/10) e o registro diz de onde veio
20. alterar para uma data que já tem outro feriado é recusado
21. alterar ou excluir uma data sem feriado avisa que não há feriado nela
22. excluir apaga só aquele dia e registra na Atividade

## MeetingServiceTest

Criar, editar e excluir reunião: conflito de sala, reunião online, permissões e o log de quem fez (Mockito, sem banco).

**Criar reunião**

1. recusa início igual ou depois do fim, sem gravar nada
2. o dono é quem está logado, mesmo que o corpo mande outro userId, e o log registra a criação
3. sala física ocupada no horário: recusa e não grava nem registra log
4. reunião online não consulta conflito: várias podem acontecer ao mesmo tempo
5. usuário do token que não existe mais no banco: recusa

**Editar reunião**

6. M1: ADMIN editando a reunião de outra pessoa fica registrado como ADMIN no log, e o dono não muda 🐞
7. o próprio dono pode editar, e o log registra o dono
8. outra pessoa sem ser ADMIN não edita, e nada é gravado
9. a checagem de conflito ignora a própria reunião (passa o id dela)
10. trocar de Online para uma sala ocupada é recusado
11. reunião inexistente: recusa

**Excluir reunião**

12. M1: ADMIN excluindo a reunião de outra pessoa fica registrado como ADMIN no log 🐞
13. outra pessoa sem ser ADMIN não exclui, e nada é registrado

## UserServiceTest

Login, cadastro com senha temporária, troca de senha e de perfil, desativação (Mockito, sem banco).

**Cadastro**

1. gera senha temporária de 10 caracteres, grava só o hash e exige troca no primeiro acesso
2. recusa e-mail inválido e e-mail já cadastrado

**Edição pelo ADMIN**

3. ninguém troca a própria role (o sistema nunca fica sem ADMIN)
4. promove outra pessoa a ADMIN
5. e-mail de outra pessoa é recusado; manter o próprio e-mail é aceito

**Desativar, reativar e resetar senha**

6. ninguém desativa a própria conta (o e-mail é comparado sem diferenciar maiúsculas)
7. desativa e reativa outra pessoa, sem apagar o cadastro
8. reset de senha: não vale para si mesmo; para outra pessoa gera senha nova e exige troca
9. usuário inexistente: recusa

**Login e autoatendimento**

10. login: senha certa entra; senha errada e usuário desativado não
11. trocar a senha exige a atual e cumpre a troca obrigatória do primeiro acesso
12. trocar o próprio e-mail exige a senha atual e não aceita e-mail de outra pessoa

## UtilsTest

Validação de e-mail, de senha e a descrição dos campos alterados no log.

**EmailValidator**

1. aceita e-mails comuns — 3 casos: `ana@exemplo.local`, `ana.souza@saude.ms.gov.br`, `a_b+c@x.io`
2. recusa e-mails malformados — 7 casos: (vazio), `sem-arroba`, `ana@`, `@exemplo.com`, `ana@exemplo`, `ana souza@exemplo.com`, `ana@@exemplo.com`
3. recusa nulo sem lançar erro

**PasswordGenerator**

4. gera 10 caracteres, sem os que se confundem (0 O 1 l I)
5. não repete senha em 500 gerações

**LogUtils**

6. lista só o que mudou, no formato antes -> depois
7. usuário aparece pelo nome, não pelo objeto
8. objetos de tipos diferentes ou nulos: erro
