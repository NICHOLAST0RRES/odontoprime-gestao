package com.odontoprime.gestao.agente.atendimento;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Protege o que o modelo sabe sobre a lista de consultas: ela é só de quem está conversando,
 * e não existe parâmetro pra pedir a de outra pessoa.
 */
class ConsultasDeQuemConversaTest {

    private final ToolCallback original = mock(ToolCallback.class);
    private final ConsultasDeQuemConversa ferramenta = new ConsultasDeQuemConversa(original);

    @Test
    void oModeloNaoSabeQueExisteIdDePaciente() {
        assertThat(ferramenta.getToolDefinition().name()).isEqualTo("consultas_do_paciente");
        assertThat(ferramenta.getToolDefinition().inputSchema())
                .contains("incluirPassadas").doesNotContain("pacienteId");
        assertThat(ferramenta.getToolDefinition().description()).doesNotContain("pacienteId");
    }

    @Test
    void oResultadoDizDeQuemSaoAsConsultas() {
        when(original.call("{}")).thenReturn("{\"consultas\": []}");

        assertThat(ferramenta.call("{}"))
                .isEqualTo(ConsultasDeQuemConversa.DE_QUEM_SAO + "{\"consultas\": []}");
    }
}
