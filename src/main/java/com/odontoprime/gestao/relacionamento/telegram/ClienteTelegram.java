package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Resposta;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Cliente da Bot API do Telegram, só com as chamadas que o Gestão usa. */
public class ClienteTelegram {

    private static final ParameterizedTypeReference<Resposta<List<Update>>> LISTA_DE_UPDATES =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient http;
    private final Duration esperaDoPolling;

    public ClienteTelegram(RestClient http, Duration esperaDoPolling) {
        this.http = http;
        this.esperaDoPolling = esperaDoPolling;
    }

    /** Long polling: o Telegram segura a requisição até chegar mensagem ou a espera acabar. */
    public List<Update> buscarAtualizacoes(long aPartirDe) {
        Resposta<List<Update>> resposta = http.get()
                .uri("/getUpdates?offset={offset}&timeout={espera}", aPartirDe, esperaDoPolling.toSeconds())
                .retrieve()
                .body(LISTA_DE_UPDATES);
        return resposta == null || resposta.result() == null ? List.of() : resposta.result();
    }

    public void enviarMensagem(long chatId, String texto) {
        enviar(Map.<String, Object>of("chat_id", chatId, "text", texto));
    }

    /** Manda o texto com o botão que compartilha o telefone de quem toca nele. */
    public void pedirTelefone(long chatId, String texto) {
        Map<String, Object> botao = Map.<String, Object>of("text", "Compartilhar meu telefone", "request_contact", true);
        Map<String, Object> teclado = Map.<String, Object>of(
                "keyboard", List.of(List.of(botao)),
                "one_time_keyboard", true,
                "resize_keyboard", true);
        enviar(Map.<String, Object>of("chat_id", chatId, "text", texto, "reply_markup", teclado));
    }

    private void enviar(Map<String, Object> corpo) {
        http.post()
                .uri("/sendMessage")
                .contentType(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .toBodilessEntity();
    }
}
