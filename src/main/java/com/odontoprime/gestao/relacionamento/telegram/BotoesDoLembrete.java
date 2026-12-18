package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram.Botao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class BotoesDoLembrete {

    /** O que cada botão faz. Só CONFIRMAR, REMARCAR e CANCELAR viram resposta do paciente. */
    public enum Acao {
        CONFIRMAR("confirmar:", RespostaDoPaciente.CONFIRMADA),
        REMARCAR("remarcar:", RespostaDoPaciente.REMARCACAO),
        /** Primeiro toque no "Não vou comparecer": só pergunta se a pessoa tem certeza. */
        PERGUNTAR_CANCELAMENTO("naovou:", null),
        /** Segundo toque, o "Sim, cancelar": aí sim vira resposta. */
        CANCELAR("cancelar:", RespostaDoPaciente.CANCELAMENTO),
        /** Desistiu de cancelar: os botões originais voltam. */
        VOLTAR("voltar:", null);

        private final String prefixo;
        private final RespostaDoPaciente resposta;

        Acao(String prefixo, RespostaDoPaciente resposta) {
            this.prefixo = prefixo;
            this.resposta = resposta;
        }

        public Optional<RespostaDoPaciente> resposta() {
            return Optional.ofNullable(resposta);
        }
    }

    private BotoesDoLembrete() {
    }

    /** Os botões do lembrete, um por linha. */
    public static List<Botao> para(UUID notificacaoId) {
        return List.of(
                botao("Confirmo", Acao.CONFIRMAR, notificacaoId),
                botao("Preciso remarcar", Acao.REMARCAR, notificacaoId),
                botao("Não vou comparecer", Acao.PERGUNTAR_CANCELAMENTO, notificacaoId));
    }

    /** Os botões que trocam os do lembrete depois do "Não vou comparecer". */
    public static List<Botao> confirmacaoDeCancelamento(UUID notificacaoId) {
        return List.of(
                botao("Sim, cancelar", Acao.CANCELAR, notificacaoId),
                botao("Voltar", Acao.VOLTAR, notificacaoId));
    }

    /** Lê o dado do toque. Vazio se não for de um botão do lembrete ou se o id não for um UUID. */
    public static Optional<ToqueLido> ler(String dado) {
        if (dado == null) {
            return Optional.empty();
        }
        for (Acao acao : Acao.values()) {
            if (dado.startsWith(acao.prefixo)) {
                return uuid(dado.substring(acao.prefixo.length()))
                        .map(id -> new ToqueLido(id, acao));
            }
        }
        return Optional.empty();
    }

    private static Botao botao(String texto, Acao acao, UUID notificacaoId) {
        return new Botao(texto, acao.prefixo + notificacaoId);
    }

    private static Optional<UUID> uuid(String texto) {
        try {
            return Optional.of(UUID.fromString(texto));
        } catch (IllegalArgumentException e) {
            return Optional.empty(); // dado adulterado
        }
    }

    public record ToqueLido(UUID notificacaoId, Acao acao) {
    }

}
