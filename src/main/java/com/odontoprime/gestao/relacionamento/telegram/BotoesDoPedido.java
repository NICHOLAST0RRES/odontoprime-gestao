package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram.Botao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Os botões que confirmam ou descartam um pedido do agente. */
final class BotoesDoPedido {

    private static final String PREFIXO = "pedido:";
    private static final String SIM = PREFIXO + "sim:";
    private static final String NAO = PREFIXO + "nao:";

    record ToqueNoBotao(String pedidoId, boolean confirmou) {
    }

    private BotoesDoPedido() {
    }

    static List<Botao> para(String pedidoId) {
        return List.of(new Botao("Confirmar", SIM + pedidoId), new Botao("Agora não", NAO + pedidoId));
    }

    /** O toque é de um pedido do agente, e não de um lembrete? */
    static boolean ehDePedido(String dado) {
        return dado != null && dado.startsWith(PREFIXO);
    }

    /** Vazio se o dado foi adulterado. */
    static Optional<ToqueNoBotao> ler(String dado) {
        if (dado == null || !(dado.startsWith(SIM) || dado.startsWith(NAO))) {
            return Optional.empty();
        }
        try {
            String id = UUID.fromString(dado.substring(SIM.length())).toString();
            return Optional.of(new ToqueNoBotao(id, dado.startsWith(SIM)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
