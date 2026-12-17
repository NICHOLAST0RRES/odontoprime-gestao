package com.odontoprime.gestao.relacionamento.telegram;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;

import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram.Botao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class BotoesDoLembrete {

    static final String CONFIRMAR = "confirmar:";
    static final String REMARCAR = "remarcar:";

    private BotoesDoLembrete() {
    }

    public static List<Botao> para(UUID notificacaoId) {
        return List.of(
                new Botao("Confirmo", CONFIRMAR + notificacaoId),
                new Botao("Preciso remarcar", REMARCAR + notificacaoId));
    }

    /** Lê o dado do toque. Vazio se não for de um botão do lembrete ou se o id não for um UUID. */
    public static Optional<ToqueLido> ler(String dado) {
        if (dado == null) {
            return Optional.empty();
        }
        if (dado.startsWith(CONFIRMAR)) {
            return uuid(dado.substring(CONFIRMAR.length()))
                    .map(id -> new ToqueLido(id, RespostaDoPaciente.CONFIRMADA));
        }
        if (dado.startsWith(REMARCAR)) {
            return uuid(dado.substring(REMARCAR.length()))
                    .map(id -> new ToqueLido(id, RespostaDoPaciente.REMARCACAO));
        }
        return Optional.empty();
    }

    private static Optional<UUID> uuid(String texto) {
        try {
            return Optional.of(UUID.fromString(texto));
        } catch (IllegalArgumentException e) {
            return Optional.empty(); // dado adulterado
        }
    }

    public record ToqueLido(UUID notificacaoId, RespostaDoPaciente resposta) {
    }
}
