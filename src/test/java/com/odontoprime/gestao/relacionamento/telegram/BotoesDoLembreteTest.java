package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete.Acao;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete.ToqueLido;
import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram.Botao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege o formato do callback_data: o que o envio monta é o que o toque consegue ler, cabe
 * no limite de 64 bytes do Telegram, o "Não vou comparecer" só pergunta (não cancela no
 * primeiro toque) e um dado adulterado não vira resposta.
 */
class BotoesDoLembreteTest {

    private static final UUID NOTIFICACAO = UUID.fromString("0199f000-0000-7000-8000-0000000000aa");

    @Test
    void oQueOEnvioMontaOToqueLe() {
        assertThat(acoes(BotoesDoLembrete.para(NOTIFICACAO)))
                .containsExactly(Acao.CONFIRMAR, Acao.REMARCAR, Acao.PERGUNTAR_CANCELAMENTO);
        assertThat(acoes(BotoesDoLembrete.confirmacaoDeCancelamento(NOTIFICACAO)))
                .containsExactly(Acao.CANCELAR, Acao.VOLTAR);
    }

    @Test
    void naoVouComparecerSoPerguntaQuemCancelaEOSegundoToque() {
        assertThat(Acao.PERGUNTAR_CANCELAMENTO.resposta()).isEmpty();
        assertThat(Acao.VOLTAR.resposta()).isEmpty();
        assertThat(Acao.CANCELAR.resposta()).contains(RespostaDoPaciente.CANCELAMENTO);
    }

    @Test
    void todoToqueLevaOIdDaNotificacao() {
        assertThat(BotoesDoLembrete.ler(BotoesDoLembrete.para(NOTIFICACAO).get(0).dado()))
                .contains(new ToqueLido(NOTIFICACAO, Acao.CONFIRMAR));
    }

    @Test
    void dadoCabeNoLimiteDoTelegram() {
        List<Botao> todos = new java.util.ArrayList<>(BotoesDoLembrete.para(NOTIFICACAO));
        todos.addAll(BotoesDoLembrete.confirmacaoDeCancelamento(NOTIFICACAO));

        assertThat(todos).allSatisfy(botao ->
                assertThat(botao.dado().getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(64));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"confirmar:nao-e-uuid", "apagar:0199f000-0000-7000-8000-0000000000aa", "confirmar:"})
    void dadoAdulteradoNaoViraResposta(String dado) {
        assertThat(BotoesDoLembrete.ler(dado)).isEmpty();
    }

    private static List<Acao> acoes(List<Botao> botoes) {
        return botoes.stream()
                .map(botao -> BotoesDoLembrete.ler(botao.dado()).orElseThrow())
                .peek(lido -> assertThat(lido.notificacaoId()).isEqualTo(NOTIFICACAO))
                .map(ToqueLido::acao)
                .toList();
    }
}
