package com.odontoprime.gestao;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a fronteira entre os módulos do Gestão. Falha se um módulo acessar uma classe interna
 * de outro (qualquer subpacote, como relacionamento.processamento), se depender de um módulo
 * que não declarou em allowedDependencies ou se dois módulos dependerem um do outro em ciclo.
 * Roda sem Docker e sem subir o Spring: analisa só as classes compiladas.
 */
class ModularidadeTest {

    private final ApplicationModules modulos = ApplicationModules.of(GestaoApplication.class);

    @Test
    void modulosRespeitamAsFronteiras() {
        modulos.verify();
    }

    @Test
    void encontraOsTresModulos() {
        // Sem esta checagem, um erro de pacote faria o verify() passar sem analisar nada.
        assertThat(modulos).hasSize(3);
    }
}
