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
    public record Update(@JsonProperty("update_id") long updateId, Mensagem message,
                         @JsonProperty("callback_query") Toque toque) {

        /** Update de mensagem, sem toque em botão. */
        public Update(long updateId, Mensagem message) {
            this(updateId, message, null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Mensagem(@JsonProperty("message_id") long id, Chat chat, Usuario from, String text, Contato contact) {

        /** Mensagem recebida, quando o id dela não importa. */
        public Mensagem(Chat chat, Usuario from, String text, Contato contact) {
            this(0, chat, from, text, contact);
        }
    }

    /** O toque num botão inline: o message é a mensagem do bot onde o botão estava. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Toque(String id, Usuario from, Mensagem message, String data) {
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
