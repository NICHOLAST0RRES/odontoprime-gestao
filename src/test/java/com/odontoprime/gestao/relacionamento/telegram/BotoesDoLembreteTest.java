package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram.Botao;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege o formato do callback_data: o que o envio monta é o que o toque consegue ler, cabe
 * no limite de 64 bytes do Telegram, e um dado adulterado não vira resposta.
 */
class BotoesDoLembreteTest {

    private static final UUID NOTIFICACAO = UUID.fromString("0199f000-0000-7000-8000-0000000000aa");

    @Test
    void oQueOEnvioMontaOToqueLe() {
        Botao confirmo = BotoesDoLembrete.para(NOTIFICACAO).get(0);
        Botao remarcar = BotoesDoLembrete.para(NOTIFICACAO).get(1);

        assertThat(BotoesDoLembrete.ler(confirmo.dado()))
                .contains(new BotoesDoLembrete.ToqueLido(NOTIFICACAO, RespostaDoPaciente.CONFIRMADA));
        assertThat(BotoesDoLembrete.ler(remarcar.dado()))
                .contains(new BotoesDoLembrete.ToqueLido(NOTIFICACAO, RespostaDoPaciente.REMARCACAO));
    }

    @Test
    void dadoCabeNoLimiteDoTelegram() {
        assertThat(BotoesDoLembrete.para(NOTIFICACAO))
                .allSatisfy(botao -> assertThat(botao.dado().getBytes(StandardCharsets.UTF_8).length)
                        .isLessThanOrEqualTo(64));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"confirmar:nao-e-uuid", "apagar:0199f000-0000-7000-8000-0000000000aa", "confirmar:"})
    void dadoAdulteradoNaoViraResposta(String dado) {
        assertThat(BotoesDoLembrete.ler(dado)).isEmpty();
    }
}
