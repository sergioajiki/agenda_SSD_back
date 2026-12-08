import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Gera docs/TESTES.md: a lista de todos os testes do back, um a um, a partir
 * dos {@code @DisplayName} das classes e métodos de teste.
 *
 * <pre>
 *   java scripts/TestDocs.java          → reescreve docs/TESTES.md
 *   java scripts/TestDocs.java --check  → só confere (o CI usa este); falha
 *                                         se o arquivo não bate com os testes
 * </pre>
 *
 * Programa de arquivo único (Java 11+ roda o .java direto), sem dependências.
 * Lê o código-fonte, não roda os testes. Ao criar uma classe de teste nova,
 * descreva-a em CLASS_INFO. Ao corrigir um defeito, registre o teste que o
 * protege em REGRESSIONS.
 */
public class TestDocs {

    static final Path TEST_ROOT = Path.of("src/test/java");
    static final Path OUT = Path.of("docs/TESTES.md");

    /** Classe de teste → {área, o que cobre}. Obrigatório para cada classe. */
    static final Map<String, String[]> CLASS_INFO = new LinkedHashMap<>();
    static {
        CLASS_INFO.put("AgendaSsdBackApplicationTests", new String[] {"Aplicação", "A aplicação sobe inteira no perfil de teste (H2 em memória)."});
        CLASS_INFO.put("MeetingServiceTest", new String[] {"Reuniões (regras)", "Criar, editar e excluir reunião: conflito de sala, reunião online, permissões e o log de quem fez (Mockito, sem banco)."});
        CLASS_INFO.put("UserServiceTest", new String[] {"Usuários (regras)", "Login, cadastro com senha temporária, troca de senha e de perfil, desativação (Mockito, sem banco)."});
        CLASS_INFO.put("UtilsTest", new String[] {"Utilitários", "Validação de e-mail, de senha e a descrição dos campos alterados no log."});
        CLASS_INFO.put("HolidayServiceTest", new String[] {"Feriados (regras)", "Troca de um ano de feriados pela lista importada (resumo do que mudou, recusas sem gravar nada), incluir/alterar/excluir um dia só e o registro na Atividade (Mockito, sem banco)."});
        CLASS_INFO.put("HolidayRepositoryTest", new String[] {"Banco", "Consultas de feriados contra o H2 de verdade: período, apagar um ano sem tocar nos vizinhos, contagem por ano e data única (@DataJpaTest)."});
        CLASS_INFO.put("MeetingRepositoryTest", new String[] {"Banco", "A consulta de sobreposição de horário contra o H2 de verdade (@DataJpaTest)."});
        CLASS_INFO.put("ApiSecurityTest", new String[] {"API e segurança", "Ponta a ponta pela API (MockMvc + H2): rotas públicas e protegidas, perfis, tokens, login, erros e log."});
    }

    /** "Classe#método" → defeito que o teste impede de voltar. */
    static final Map<String, String> REGRESSIONS = new LinkedHashMap<>();
    static {
        REGRESSIONS.put("MeetingServiceTest#adminEditIsLoggedAsAdmin",
                "M1, 1.6.0 — o ADMIN que editava a reunião de outra pessoa ficava registrado no log como se fosse o dono.");
        REGRESSIONS.put("MeetingServiceTest#adminDeleteIsLoggedAsAdmin",
                "M1, 1.6.0 — o mesmo na exclusão.");
        REGRESSIONS.put("ApiSecurityTest#deleteFlowAndLog",
                "M1, 1.6.0 — o mesmo, conferido pela API.");
        REGRESSIONS.put("ApiSecurityTest#unknownEmailLooksLikeWrongPassword",
                "1.6.1 (etapa 2 dos testes) — no login, e-mail não cadastrado dava 400 e senha errada 401: dava para descobrir quais e-mails existem.");
    }

    record TestCase(String clazz, String method, String group, String name, int cases, List<String> values, boolean disabled) {}

    static final Pattern DISPLAY = Pattern.compile("@DisplayName\\(\"((?:[^\"\\\\]|\\\\.)*)\"\\)");
    static final Pattern CLASS_DECL = Pattern.compile("\\bclass\\s+(\\w+)");
    static final Pattern METHOD_DECL = Pattern.compile("\\bvoid\\s+(\\w+)\\s*\\(");
    static final Pattern STRING_LIT = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    public static void main(String[] args) throws IOException {
        List<TestCase> tests = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.walk(TEST_ROOT)) {
            files = s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        for (Path f : files) tests.addAll(parse(f));

        List<String> problems = new ArrayList<>();
        Map<String, List<TestCase>> byClass = new LinkedHashMap<>();
        for (TestCase t : tests) byClass.computeIfAbsent(t.clazz(), k -> new ArrayList<>()).add(t);
        for (String c : byClass.keySet()) {
            if (!CLASS_INFO.containsKey(c)) problems.add("Classe sem descrição em CLASS_INFO (scripts/TestDocs.java): " + c);
        }
        for (String key : REGRESSIONS.keySet()) {
            boolean found = tests.stream().anyMatch(t -> (t.clazz() + "#" + t.method()).equals(key));
            if (!found) problems.add("Teste de REGRESSIONS não existe mais (renomeado?): " + key);
        }
        if (!problems.isEmpty()) {
            problems.forEach(System.err::println);
            System.exit(1);
        }

        String doc = render(tests, byClass);
        if (List.of(args).contains("--check")) {
            String current = Files.exists(OUT) ? Files.readString(OUT, StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
            if (!current.equals(doc)) {
                System.err.println(OUT + " está desatualizado. Rode \"java scripts/TestDocs.java\" e faça commit do arquivo.");
                System.exit(1);
            }
            System.out.println(OUT + " em dia.");
        } else {
            Files.writeString(OUT, doc, StandardCharsets.UTF_8);
            System.out.println(OUT + " gerado.");
        }
    }

    /** Lê um arquivo de teste: classes aninhadas (@Nested), seus nomes e os métodos de teste. */
    static List<TestCase> parse(Path file) throws IOException {
        List<TestCase> out = new ArrayList<>();
        String topClass = null;
        // Pilha de classes abertas: {nome de exibição, profundidade de chaves onde abriu}
        List<Object[]> stack = new ArrayList<>();
        int depth = 0;
        String pendingDisplay = null;
        boolean pendingTest = false, pendingParam = false, pendingDisabled = false;
        List<String> pendingValues = null;

        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (line.startsWith("//") || line.startsWith("*") || line.startsWith("/*")) continue;

            Matcher d = DISPLAY.matcher(line);
            if (d.find()) pendingDisplay = d.group(1).replace("\\\"", "\"");
            if (line.startsWith("@Test")) pendingTest = true;
            if (line.startsWith("@ParameterizedTest")) pendingParam = true;
            if (line.startsWith("@Disabled")) pendingDisabled = true;
            if (line.startsWith("@ValueSource")) {
                pendingValues = new ArrayList<>();
                Matcher m = STRING_LIT.matcher(line);
                while (m.find()) pendingValues.add(m.group(1));
            } else if (line.matches("@(CsvSource|MethodSource|EnumSource|CsvFileSource|ArgumentsSource).*")) {
                throw new IllegalStateException(file + ": fonte de parâmetros sem suporte no gerador: " + line);
            }

            if (!line.startsWith("@")) {
                Matcher c = CLASS_DECL.matcher(line);
                Matcher m = METHOD_DECL.matcher(line);
                if (c.find() && line.endsWith("{")) {
                    String name = c.group(1);
                    if (topClass == null) {
                        topClass = name;
                        stack.add(new Object[] {"", depth});
                    } else {
                        stack.add(new Object[] {pendingDisplay != null ? pendingDisplay : name, depth});
                    }
                    pendingDisplay = null;
                } else if (m.find() && (pendingTest || pendingParam)) {
                    String group = stack.stream().map(o -> (String) o[0]).filter(s -> !s.isEmpty())
                            .reduce((a, b) -> a + " › " + b).orElse("");
                    List<String> values = pendingParam ? (pendingValues != null ? pendingValues : List.of()) : List.of();
                    if (pendingParam && values.isEmpty()) {
                        throw new IllegalStateException(file + ": @ParameterizedTest sem @ValueSource legível em " + m.group(1));
                    }
                    out.add(new TestCase(topClass, m.group(1), group,
                            pendingDisplay != null ? pendingDisplay : m.group(1),
                            pendingParam ? values.size() : 1, values, pendingDisabled));
                    pendingDisplay = null;
                    pendingTest = pendingParam = pendingDisabled = false;
                    pendingValues = null;
                } else if (line.contains("(") || line.contains("=")) {
                    // outra declaração (campo, método auxiliar): anotações pendentes não são dela
                    if (!pendingTest && !pendingParam) pendingDisplay = null;
                }
            }

            String code = STRING_LIT.matcher(line).replaceAll("\"\"").replaceAll("'.'", "''");
            int slash = code.indexOf("//");
            if (slash >= 0) code = code.substring(0, slash);
            for (char ch : code.toCharArray()) {
                if (ch == '{') depth++;
                else if (ch == '}') {
                    depth--;
                    if (!stack.isEmpty() && (int) stack.get(stack.size() - 1)[1] == depth) stack.remove(stack.size() - 1);
                }
            }
        }
        return out;
    }

    static String render(List<TestCase> tests, Map<String, List<TestCase>> byClass) {
        int total = tests.stream().mapToInt(TestCase::cases).sum();
        StringBuilder sb = new StringBuilder();
        sb.append("# Testes do back — lista completa\n\n");
        sb.append("> **Gerado automaticamente** por `java scripts/TestDocs.java` a partir dos `@DisplayName` dos testes. ")
          .append("Não edite à mão: mude o teste (ou as descrições em `scripts/TestDocs.java`) e gere de novo. ")
          .append("O CI roda `java scripts/TestDocs.java --check` e reprova o commit se esta lista não bater com os testes.\n\n");
        sb.append("**").append(total).append(" testes** (").append(tests.size()).append(" métodos; os parametrizados contam um teste por caso, como no `./mvnw test`) em ")
          .append(byClass.size()).append(" classes. Rodar: `./mvnw test`. Como e por que os testes são feitos assim: `docs/DOCUMENTACAO_TECNICA.md`, seção 6.\n\n");
        sb.append("🐞 = o teste protege a correção de um defeito real (regra: toda correção vem com um teste).\n\n");

        sb.append("## Resumo\n\n| Classe | Área | Testes |\n|---|---|---:|\n");
        for (var e : byClass.entrySet()) {
            int n = e.getValue().stream().mapToInt(TestCase::cases).sum();
            sb.append("| [`").append(e.getKey()).append("`](#").append(e.getKey().toLowerCase()).append(") | ")
              .append(CLASS_INFO.get(e.getKey())[0]).append(" | ").append(n).append(" |\n");
        }
        sb.append("| **Total** | | **").append(total).append("** |\n\n");

        sb.append("## Defeitos corrigidos protegidos por teste\n\n| Teste | Defeito |\n|---|---|\n");
        for (var e : REGRESSIONS.entrySet()) {
            TestCase t = tests.stream().filter(x -> (x.clazz() + "#" + x.method()).equals(e.getKey())).findFirst().orElseThrow();
            sb.append("| `").append(t.clazz()).append("` › ").append(t.name()).append(" | ").append(e.getValue()).append(" |\n");
        }
        sb.append("\n");

        for (var e : byClass.entrySet()) {
            sb.append("## ").append(e.getKey()).append("\n\n").append(CLASS_INFO.get(e.getKey())[1]).append("\n\n");
            String group = null;
            int n = 0;
            for (TestCase t : e.getValue()) {
                if (!t.group().equals(group)) {
                    if (group != null) sb.append("\n");
                    group = t.group();
                    if (!group.isEmpty()) sb.append("**").append(group).append("**\n\n");
                }
                n++;
                sb.append(n).append(". ").append(t.name());
                if (t.cases() > 1) sb.append(" — ").append(t.cases()).append(" casos: ")
                        .append(String.join(", ", t.values().stream().map(v -> v.isEmpty() ? "(vazio)" : "`" + v + "`").toList()));
                if (t.disabled()) sb.append(" *(desligado)*");
                if (REGRESSIONS.containsKey(t.clazz() + "#" + t.method())) sb.append(" 🐞");
                sb.append("\n");
            }
            sb.append("\n");
        }
        return sb.toString().stripTrailing() + "\n";
    }
}
