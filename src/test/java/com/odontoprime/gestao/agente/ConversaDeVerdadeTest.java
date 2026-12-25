package com.odontoprime.gestao.agente;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Conversa de verdade, sob demanda: usa o Bedrock (gasta crédito) e o Atendimento do compose. */
@EnabledIfEnvironmentVariable(named = "PERGUNTA", matches = ".+")
class ConversaDeVerdadeTest extends TesteDeIntegracao {

    @Autowired
    private AgenteDaClinica agente;

    @Test
    void respondeAPergunta() {
        relogio.ajustar(OffsetDateTime.now());   // o relógio dos testes fica em outubro

        String resposta = agente.responder(System.getenv("TELEFONE"), System.getenv("PERGUNTA"));

        System.out.println("\n>>> " + resposta + "\n");
        assertThat(resposta).isNotEqualTo(AgenteDaClinica.INDISPONIVEL);
    }
}
