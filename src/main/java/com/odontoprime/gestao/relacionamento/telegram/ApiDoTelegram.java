package com.odontoprime.gestao.relacionamento.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** O pedaço da Bot API do Telegram que o Gestão lê. */
public final class ApiDoTelegram {

    private ApiDoTelegram() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Resposta<T>(boolean ok, T result, String description) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Update(@JsonProperty("update_id") long updateId, Mensagem message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Mensagem(Chat chat, Usuario from, String text, Contato contact) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Chat(long id, String type) {

        /** Conversa direta com o bot. Grupos e canais ficam de fora. */
        public boolean privado() {
            return "private".equals(type);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usuario(long id) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Contato(@JsonProperty("phone_number") String telefone,
                          @JsonProperty("user_id") Long usuarioId) {

        /** O contato é de quem mandou? Sem isso, alguém vincularia o telefone de outra pessoa. */
        public boolean ehDe(long remetente) {
            return usuarioId != null && usuarioId == remetente;
        }
    }
}
