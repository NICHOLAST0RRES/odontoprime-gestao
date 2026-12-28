package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ToqueNoLembrete;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.util.List;

/** Long polling: busca as mensagens novas do bot e entrega uma por uma. */
@Component
class ReceptorDoTelegram {

    private static final Logger log = LoggerFactory.getLogger(ReceptorDoTelegram.class);

    private final ClienteTelegram telegram;
    private final VinculoDoTelegram vinculo;
    private final PropriedadesDoTelegram propriedades;
    private final ToqueNoLembrete toqueNoLembrete;
    private final ToqueNoPedido toqueNoPedido;

    // Em memória: depois de reiniciar, o Telegram reenvia o que não foi confirmado,
    // e a vinculação é idempotente.
    private long proximoUpdate = 0;

    ReceptorDoTelegram(ClienteTelegram telegram, VinculoDoTelegram vinculo, PropriedadesDoTelegram propriedades,
                       ToqueNoLembrete toqueNoLembrete, ToqueNoPedido toqueNoPedido) {
        this.telegram = telegram;
        this.vinculo = vinculo;
        this.propriedades = propriedades;
        this.toqueNoLembrete = toqueNoLembrete;
        this.toqueNoPedido = toqueNoPedido;
    }

    @Scheduled(fixedDelayString = "${gestao.telegram.intervalo-do-polling:PT1S}")
    void buscarMensagens() {
        if (!propriedades.ativo()) {
            return;
        }

        List<Update> updates;
        try {
            updates = telegram.buscarAtualizacoes(proximoUpdate);
        } catch (RestClientException e) {
            // Só o nome da exceção: a mensagem traz a URL, e a URL traz o token do bot.
            log.warn("Telegram indisponível ({}), nova tentativa no próximo ciclo", e.getClass().getSimpleName());
            return;
        }

        for (Update update : updates) {
            // Avança antes de tratar: uma mensagem que sempre falha não trava as outras.
            proximoUpdate = update.updateId() + 1;
            try {
                if (update.toque() != null && BotoesDoPedido.ehDePedido(update.toque().data())) {
                    toqueNoPedido.tratar(update.toque());
                } else if (update.toque() != null) {
                    toqueNoLembrete.tratar(update.toque());
                } else {
                    vinculo.tratar(update);
                }
            } catch (RestClientException e) {
                log.warn("Falha ao responder o update {} ({})", update.updateId(), e.getClass().getSimpleName());
            } catch (RuntimeException e) {
                log.warn("Falha ao tratar o update {}", update.updateId(), e);
            }

        }
    }
}
