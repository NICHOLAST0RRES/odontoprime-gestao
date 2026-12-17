package com.odontoprime.gestao.relacionamento.telegram;
import com.odontoprime.gestao.relacionamento.confirmacao.Desfecho;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaAoLembrete;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;


import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete.ToqueLido;
import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Trata o toque nos botões do lembrete: grava a resposta (pela RespostaAoLembrete) e só
 * depois fala com o Telegram, fora da transação.
 */
@Service
public class ToqueNoLembrete {

    static final String AVISO_CONFIRMADA = "Presença confirmada!";
    static final String AVISO_REMARCACAO = "Pedido de remarcação registrado.";
    static final String AVISO_JA_RESPONDIDA = "Você já respondeu a este lembrete.";
    static final String AVISO_CONSULTA_MUDOU = "Esta consulta mudou. Fale com a clínica.";
    static final String AVISO_INVALIDO = "Este botão não é válido.";

    static final String MENSAGEM_CONFIRMADA = "Presença confirmada. Até lá!";
    static final String MENSAGEM_REMARCACAO = "Certo! A clínica vai entrar em contato pra combinar um novo horário.";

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
        RespostaDoPaciente resposta = lido.get().resposta();
        Desfecho desfecho = respostas.registrar(lido.get().notificacaoId(), chatId, resposta);

        switch (desfecho) {
            case REGISTRADA -> {
                boolean confirmou = resposta == RespostaDoPaciente.CONFIRMADA;
                telegram.responderToque(toque.id(), confirmou ? AVISO_CONFIRMADA : AVISO_REMARCACAO);
                telegram.removerBotoes(chatId, toque.message().id());
                telegram.enviarMensagem(chatId, confirmou ? MENSAGEM_CONFIRMADA : MENSAGEM_REMARCACAO);
            }
            case JA_RESPONDIDA -> {
                telegram.responderToque(toque.id(), AVISO_JA_RESPONDIDA);
                telegram.removerBotoes(chatId, toque.message().id());
            }
            case CONSULTA_MUDOU -> {
                telegram.responderToque(toque.id(), AVISO_CONSULTA_MUDOU);
                telegram.removerBotoes(chatId, toque.message().id());
            }
            case NAO_ENCONTRADA -> telegram.responderToque(toque.id(), AVISO_INVALIDO);
        }
    }
}
