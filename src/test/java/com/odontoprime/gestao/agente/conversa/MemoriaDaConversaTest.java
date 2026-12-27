package com.odontoprime.gestao.agente.conversa;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Protege a memória curta, com um Redis de verdade: a ordem e o autor de cada mensagem,
 * o tamanho máximo, a separação entre pacientes e o prazo pra conversa sumir.
 */
class MemoriaDaConversaTest extends TesteDeIntegracao {

    private static final String MARIA = "5571999998888";
    private static final String JOAO = "5571988887777";

    @Autowired
    private MemoriaDaConversa memoria;

    @Test
    void devolveAConversaNaOrdemComQuemDisseOQue() {
        memoria.guardar(MARIA, "tem horário segunda?", "Tem, com a Dra. Ana e o Dr. Carlos.\nQual prefere?");
        memoria.guardar(MARIA, "Dra. Ana", "Ela tem às 08:00.");

        assertThat(memoria.historico(MARIA)).extracting(Message::getMessageType, Message::getText).containsExactly(
                tuple(MessageType.USER, "tem horário segunda?"),
                tuple(MessageType.ASSISTANT, "Tem, com a Dra. Ana e o Dr. Carlos.\nQual prefere?"),
                tuple(MessageType.USER, "Dra. Ana"),
                tuple(MessageType.ASSISTANT, "Ela tem às 08:00."));
    }

    @Test
    void guardaSoAsUltimasMensagens() {
        for (int i = 1; i <= 7; i++) {
            memoria.guardar(MARIA, "pergunta " + i, "resposta " + i);
        }

        List<Message> historico = memoria.historico(MARIA);

        assertThat(historico).hasSize(MemoriaDaConversa.MENSAGENS);
        assertThat(historico.get(0).getText()).isEqualTo("pergunta 3");
        assertThat(historico.get(9).getText()).isEqualTo("resposta 7");
    }

    @Test
    void umPacienteNaoVeAConversaDoOutro() {
        memoria.guardar(MARIA, "tem horário?", "Tem.");

        assertThat(memoria.historico(JOAO)).isEmpty();
    }

    @Test
    void conversaParadaSomeSozinha() {
        memoria.guardar(MARIA, "tem horário?", "Tem.");

        assertThat(redis.getExpire(MemoriaDaConversa.chave(MARIA)))
                .isPositive().isLessThanOrEqualTo(MemoriaDaConversa.VALIDADE.toSeconds());
    }
}
