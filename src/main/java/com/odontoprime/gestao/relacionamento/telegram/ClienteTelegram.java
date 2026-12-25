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


    public record Botao(String texto, String dado) { }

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

    /**
     * Manda o texto e tira o teclado de resposta da conversa. Sem isso, o botão de compartilhar
     * o telefone continua a um toque de distância, no ícone de teclado do Telegram.
     */
    public void enviarTirandoTeclado(long chatId, String texto) {
        Map<String, Object> semTeclado = Map.<String, Object>of("remove_keyboard", true);
        enviar(Map.<String, Object>of("chat_id", chatId, "text", texto, "reply_markup", semTeclado));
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

    /** Manda o texto com botões inline, todos numa linha, colados na mensagem. */
    /** Manda o texto com botões inline colados na mensagem, um botão por linha. */
    public void enviarComBotoes(long chatId, String texto, List<Botao> botoes) {
        enviar(Map.<String, Object>of("chat_id", chatId, "text", texto, "reply_markup", tecladoInline(botoes)));
    }

    /** Mostra "digitando..." na conversa por alguns segundos. */
    public void mostrarDigitando(long chatId) {
        chamar("/sendChatAction", Map.<String, Object>of("chat_id", chatId, "action", "typing"));
    }

    /** Responde ao toque: para o "carregando" do botão e mostra um aviso curto. */
    public void responderToque(String toqueId, String aviso) {
        chamar("/answerCallbackQuery", Map.<String, Object>of("callback_query_id", toqueId, "text", aviso));
    }

    /** Tira os botões inline de uma mensagem do bot. */
    public void removerBotoes(long chatId, long mensagemId) {
        trocarBotoes(chatId, mensagemId, List.of());
    }

    public void trocarBotoes(long chatId, long mensagemId, List<Botao> botoes) {
        chamar("/editMessageReplyMarkup", Map.<String, Object>of(
                "chat_id", chatId, "message_id", mensagemId, "reply_markup", tecladoInline(botoes)));
    }


    private static Map<String, Object> tecladoInline(List<Botao> botoes) {
        List<List<Map<String, Object>>> linhas = botoes.stream()
                .map(botao -> List.of(Map.<String, Object>of("text", botao.texto(), "callback_data", botao.dado())))
                .toList();
        return Map.<String, Object>of("inline_keyboard", linhas);
    }


    private void enviar(Map<String, Object> corpo) {
        chamar("/sendMessage", corpo);
    }

    private void chamar(String metodo, Map<String, Object> corpo) {
        http.post()
                .uri(metodo)
                .contentType(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .toBodilessEntity();
    }
}
