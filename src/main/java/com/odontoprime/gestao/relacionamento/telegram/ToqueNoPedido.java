package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.BotoesDoPedido.ToqueNoBotao;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Recebe o toque num pedido do agente e passa pra fila da conversa, sem segurar o receptor. */
@Component
class ToqueNoPedido {

    static final String AVISO_CONFIRMOU = "Um instante...";
    static final String AVISO_DESISTIU = "Tudo bem.";
    static final String AVISO_OCUPADO = "Muitas conversas agora. Toque de novo em instantes.";
    static final String AVISO_INVALIDO = "Este botão não é válido.";

    private final VinculoDoTelegram vinculo;
    private final ConversaComOAgente conversa;
    private final ClienteTelegram telegram;

    ToqueNoPedido(VinculoDoTelegram vinculo, ConversaComOAgente conversa, ClienteTelegram telegram) {
        this.vinculo = vinculo;
        this.conversa = conversa;
        this.telegram = telegram;
    }

    void tratar(ApiDoTelegram.Toque toque) {
        Optional<ToqueNoBotao> lido = BotoesDoPedido.ler(toque.data());
        // O telefone vem do vínculo do chat, nunca do botão: ninguém confirma o pedido de outra pessoa.
        Optional<String> telefone = toque.message() == null
                ? Optional.empty() : vinculo.telefoneVinculadoA(toque.message().chat().id());
        if (lido.isEmpty() || telefone.isEmpty()) {
            telegram.responderToque(toque.id(), AVISO_INVALIDO);
            return;
        }

        long chatId = toque.message().chat().id();
        boolean confirmou = lido.get().confirmou();
        if (!conversa.receberToque(chatId, telefone.get(), lido.get().pedidoId(), confirmou)) {
            // Os botões ficam: o pedido continua valendo.
            telegram.responderToque(toque.id(), AVISO_OCUPADO);
            return;
        }
        telegram.responderToque(toque.id(), confirmou ? AVISO_CONFIRMOU : AVISO_DESISTIU);
        telegram.removerBotoes(chatId, toque.message().id());
    }
}
