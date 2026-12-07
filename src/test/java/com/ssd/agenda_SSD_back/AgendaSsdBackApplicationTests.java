package com.ssd.agenda_SSD_back;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Confere que a aplicação inteira sobe (beans, segurança, JPA) com o perfil
 * "test": banco H2 em memória, sem data.sql e sem backup agendado.
 *
 * O @ActiveProfiles repete o que o maven-surefire-plugin já liga no pom.xml,
 * para o teste usar o mesmo perfil quando é rodado pelo editor (IntelliJ,
 * VS Code), fora do Maven — senão abriria o banco de desenvolvimento.
 */
@SpringBootTest
@ActiveProfiles("test")
class AgendaSsdBackApplicationTests {

	@Test
	@DisplayName("a aplicação sobe inteira (beans, segurança e banco) no perfil de teste")
	void contextLoads() {
	}

}
