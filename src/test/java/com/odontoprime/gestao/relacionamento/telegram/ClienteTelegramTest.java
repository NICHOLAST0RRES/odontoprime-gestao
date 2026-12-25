package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Protege o contrato com a Bot API, com um servidor HTTP falso no lugar do Telegram:
 * o JSON em snake_case chega aos records, o botão de contato sai no formato certo
 * e um erro da API vira exceção em vez de passar em silêncio.
 */
class ClienteTelegramTest {

    private static final String API = "https://api.telegram.org/botTOKEN";

    private MockRestServiceServer servidor;
    private ClienteTelegram cliente;

    @BeforeEach
    void montar() {
        RestClient.Builder builder = RestClient.builder().baseUrl(API);
        servidor = MockRestServiceServer.bindTo(builder).build();
        cliente = new ClienteTelegram(builder.build(), Duration.ofSeconds(25));
    }

    @Test
    void leOContatoDoGetUpdates() {
        servidor.expect(requestTo(API + "/getUpdates?offset=7&timeout=25"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"ok": true, "result": [{
                            "update_id": 7,
                            "message": {
                                "message_id": 1, "date": 1700000000,
                                "chat": {"id": 42, "type": "private"},
                                "from": {"id": 99, "is_bot": false, "first_name": "Ana"},
                                "contact": {"phone_number": "+5571999998888", "first_name": "Ana", "user_id": 99}
                            }
                        }]}
                        """, MediaType.APPLICATION_JSON));

        List<Update> updates = cliente.buscarAtualizacoes(7);

        assertThat(updates).hasSize(1);
        Update update = updates.get(0);
        assertThat(update.updateId()).isEqualTo(7);
        assertThat(update.message().chat().id()).isEqualTo(42);
        assertThat(update.message().chat().privado()).isTrue();
        assertThat(update.message().contact().telefone()).isEqualTo("+5571999998888");
        assertThat(update.message().contact().ehDe(99)).isTrue();
        servidor.verify();
    }

    @Test
    void mostrarDigitandoMandaAAcaoNaConversa() {
        servidor.expect(requestTo(API + "/sendChatAction"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.chat_id").value(42))
                .andExpect(jsonPath("$.action").value("typing"))
                .andRespond(withSuccess("{\"ok\": true}", MediaType.APPLICATION_JSON));

        cliente.mostrarDigitando(42);

        servidor.verify();
    }

    @Test
    void pedirTelefoneMandaOBotaoDeContato() {
        servidor.expect(requestTo(API + "/sendMessage"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.chat_id").value(42))
                .andExpect(jsonPath("$.reply_markup.keyboard[0][0].request_contact").value(true))
                .andRespond(withSuccess("{\"ok\": true, \"result\": {}}", MediaType.APPLICATION_JSON));

        cliente.pedirTelefone(42, "Compartilhe seu telefone");

        servidor.verify();
    }

    @Test
    void leOToqueNumBotaoDoGetUpdates() {
        servidor.expect(requestTo(API + "/getUpdates?offset=8&timeout=25"))
                .andRespond(withSuccess("""
                        {"ok": true, "result": [{
                            "update_id": 8,
                            "callback_query": {
                                "id": "toque-1",
                                "from": {"id": 99, "is_bot": false, "first_name": "Ana"},
                                "message": {"message_id": 555, "date": 1700000000,
                                            "chat": {"id": 42, "type": "private"}, "text": "Lembrete..."},
                                "data": "confirmar:0199f000-0000-7000-8000-0000000000aa"
                            }
                        }]}
                        """, MediaType.APPLICATION_JSON));

        Update update = cliente.buscarAtualizacoes(8).get(0);

        assertThat(update.message()).isNull();
        assertThat(update.toque().id()).isEqualTo("toque-1");
        assertThat(update.toque().message().id()).isEqualTo(555);
        assertThat(update.toque().message().chat().id()).isEqualTo(42);
        assertThat(update.toque().data()).isEqualTo("confirmar:0199f000-0000-7000-8000-0000000000aa");
    }

    @Test
    void enviarComBotoesMandaOTecladoInline() {
        servidor.expect(requestTo(API + "/sendMessage"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.chat_id").value(42))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[0][0].text").value("Confirmo"))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[0][0].callback_data").value("confirmar:x"))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[1][0].callback_data").value("remarcar:x"))
                .andRespond(withSuccess("{\"ok\": true, \"result\": {}}", MediaType.APPLICATION_JSON));

        cliente.enviarComBotoes(42, "Você confirma?", List.of(
                new ClienteTelegram.Botao("Confirmo", "confirmar:x"),
                new ClienteTelegram.Botao("Preciso remarcar", "remarcar:x")));

        servidor.verify();
    }

    @Test
    void responderToqueUsaOIdDoToque() {
        servidor.expect(requestTo(API + "/answerCallbackQuery"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.callback_query_id").value("toque-1"))
                .andExpect(jsonPath("$.text").value("Presença confirmada!"))
                .andRespond(withSuccess("{\"ok\": true, \"result\": true}", MediaType.APPLICATION_JSON));

        cliente.responderToque("toque-1", "Presença confirmada!");

        servidor.verify();
    }

    @Test
    void trocarBotoesColocaOsNovosNaMensagem() {
        servidor.expect(requestTo(API + "/editMessageReplyMarkup"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.message_id").value(555))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[0][0].text").value("Sim, cancelar"))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[1][0].text").value("Voltar"))
                .andRespond(withSuccess("{\"ok\": true, \"result\": {}}", MediaType.APPLICATION_JSON));

        cliente.trocarBotoes(42, 555, List.of(
                new ClienteTelegram.Botao("Sim, cancelar", "cancelar:x"),
                new ClienteTelegram.Botao("Voltar", "voltar:x")));

        servidor.verify();
    }

    @Test
    void removerBotoesEditaOTecladoDaMensagem() {
        servidor.expect(requestTo(API + "/editMessageReplyMarkup"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.chat_id").value(42))
                .andExpect(jsonPath("$.message_id").value(555))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard").isEmpty())
                .andRespond(withSuccess("{\"ok\": true, \"result\": {}}", MediaType.APPLICATION_JSON));

        cliente.removerBotoes(42, 555);

        servidor.verify();
    }

    @Test
    void enviarTirandoTecladoRemoveOTecladoDeResposta() {
        servidor.expect(requestTo(API + "/sendMessage"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.chat_id").value(42))
                .andExpect(jsonPath("$.reply_markup.remove_keyboard").value(true))
                .andRespond(withSuccess("{\"ok\": true, \"result\": {}}", MediaType.APPLICATION_JSON));

        cliente.enviarTirandoTeclado(42, "Pronto!");

        servidor.verify();
    }

    @Test
    void erroDaApiViraExcecao() {
        servidor.expect(requestTo(API + "/sendMessage"))
                .andRespond(withBadRequest().body("{\"ok\": false, \"description\": \"chat not found\"}"));

        assertThatThrownBy(() -> cliente.enviarMensagem(42, "oi"))
                .isInstanceOf(RestClientException.class);
    }
}
