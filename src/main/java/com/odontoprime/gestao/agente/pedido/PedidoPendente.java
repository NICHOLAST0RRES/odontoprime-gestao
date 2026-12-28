package com.odontoprime.gestao.agente.pedido;

import java.util.Map;

/**
 * Uma mudança na agenda à espera do toque do paciente. O resumo e os argumentos nascem juntos:
 * o que o paciente lê é o que vai ser executado.
 */
public record PedidoPendente(String id, Alteracao alteracao, Map<String, Object> argumentos, String resumo) {

    /** O texto que vai com os botões. É escrito pelo código, nunca pelo modelo. */
    public String textoDaConfirmacao() {
        return alteracao.pergunta() + "\n\n" + resumo;
    }

    public String textoDoSucesso() {
        return alteracao.sucesso() + "\n\n" + resumo;
    }
}
