package com.odontoprime.gestao.relacionamento.telegram;



import com.odontoprime.gestao.relacionamento.confirmacao.Desfecho;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaAoLembrete;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete.Acao;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete.ToqueLido;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

/**
 * Trata o toque nos botões do lembrete: grava a resposta (pela RespostaAoLembrete) e só
 * depois fala com o Telegram, fora da transação.
 */
@Service
public class ToqueNoLembrete {

    static final String AVISO_CONFIRMADA = "Presença confirmada!";
    static final String AVISO_REMARCACAO = "Pedido de remarcação registrado.";
    static final String AVISO_CANCELAMENTO = "Cancelamento solicitado.";
    static final String AVISO_TEM_CERTEZA = "Tem certeza? Confirme abaixo.";
    static final String AVISO_VOLTAR = "Tudo bem, nada foi alterado.";
    static final String AVISO_JA_RESPONDIDA = "Você já respondeu a este lembrete.";
    static final String AVISO_CONSULTA_MUDOU = "Esta consulta mudou. Fale com a clínica.";
    static final String AVISO_INVALIDO = "Este botão não é válido.";

    static final String MENSAGEM_CONFIRMADA = "Presença confirmada. Até lá!";
    static final String MENSAGEM_REMARCACAO = "Certo! A clínica vai entrar em contato pra combinar um novo horário.";
    static final String MENSAGEM_CANCELAMENTO = "Certo, pedimos o cancelamento da sua consulta. A confirmação chega por aqui.";

    private static final Map<RespostaDoPaciente, String> AVISOS = Map.of(
            RespostaDoPaciente.CONFIRMADA, AVISO_CONFIRMADA,
            RespostaDoPaciente.REMARCACAO, AVISO_REMARCACAO,
            RespostaDoPaciente.CANCELAMENTO, AVISO_CANCELAMENTO);

    private static final Map<RespostaDoPaciente, String> MENSAGENS = Map.of(
            RespostaDoPaciente.CONFIRMADA, MENSAGEM_CONFIRMADA,
            RespostaDoPaciente.REMARCACAO, MENSAGEM_REMARCACAO,
            RespostaDoPaciente.CANCELAMENTO, MENSAGEM_CANCELAMENTO);

    private final RespostaAoLembrete respostas;
    private final ClienteTelegram telegram;

    public ToqueNoLembrete(RespostaAoLembrete respostas, ClienteTelegram telegram) {
        this.respostas = respostas;
        this.telegram = telegram;
    }

    public void tratar(ApiDoTelegram.Toque toque) {
        Optional<ToqueLido> lido = BotoesDoLembrete.ler(toque.data());
        if (lido.isEmpty() || toque.message() == null) {
            telegram.responderToque(toque.id(), AVISO_INVALIDO);
            return;
        }

        long chatId = toque.message().chat().id();
        long mensagemId = toque.message().id();
        ToqueLido toqueLido = lido.get();

        // Os dois passos do cancelamento: só trocam os botões, nada é gravado.
        if (toqueLido.acao() == Acao.PERGUNTAR_CANCELAMENTO) {
            telegram.responderToque(toque.id(), AVISO_TEM_CERTEZA);
            telegram.trocarBotoes(chatId, mensagemId,
                    BotoesDoLembrete.confirmacaoDeCancelamento(toqueLido.notificacaoId()));
            return;
        }
        if (toqueLido.acao() == Acao.VOLTAR) {
            telegram.responderToque(toque.id(), AVISO_VOLTAR);
            telegram.trocarBotoes(chatId, mensagemId, BotoesDoLembrete.para(toqueLido.notificacaoId()));
            return;
        }

        RespostaDoPaciente resposta = toqueLido.acao().resposta().orElseThrow();
        Desfecho desfecho = respostas.registrar(toqueLido.notificacaoId(), chatId, resposta);

        switch (desfecho) {
            case REGISTRADA -> {
                telegram.responderToque(toque.id(), AVISOS.get(resposta));
                telegram.removerBotoes(chatId, mensagemId);
                telegram.enviarMensagem(chatId, MENSAGENS.get(resposta));
            }
            case JA_RESPONDIDA -> {
                telegram.responderToque(toque.id(), AVISO_JA_RESPONDIDA);
                telegram.removerBotoes(chatId, mensagemId);
            }
            case CONSULTA_MUDOU -> {
                telegram.responderToque(toque.id(), AVISO_CONSULTA_MUDOU);
                telegram.removerBotoes(chatId, mensagemId);
            }
            case NAO_ENCONTRADA -> telegram.responderToque(toque.id(), AVISO_INVALIDO);
        }
    }
}
