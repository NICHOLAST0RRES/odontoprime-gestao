package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.agente.AgenteDaClinica;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

/** Leva as perguntas dos pacientes ao agente sem segurar o receptor do Telegram. */
@Component
public class ConversaComOAgente implements DisposableBean {

    static final int FILAS = 4;
    static final int MENSAGENS_POR_FILA = 10;
    static final int TAMANHO_MAXIMO = 500;
    static final String OCUPADO = "Estou com muitas conversas agora. Tente de novo em instantes, por favor.";
    static final String MENSAGEM_LONGA = "Sua mensagem ficou longa demais pra mim. Pode resumir em poucas frases?";

    private static final Logger log = LoggerFactory.getLogger(ConversaComOAgente.class);

    private final AgenteDaClinica agente;
    private final ClienteTelegram telegram;
    private final List<ThreadPoolExecutor> filas;

    public ConversaComOAgente(AgenteDaClinica agente, ClienteTelegram telegram) {
        this.agente = agente;
        this.telegram = telegram;
        CustomizableThreadFactory threads = new CustomizableThreadFactory("agente-");
        this.filas = IntStream.range(0, FILAS)
                .mapToObj(i -> new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                        new ArrayBlockingQueue<>(MENSAGENS_POR_FILA), threads))
                .toList();
    }

    /** Só texto livre vai pro agente: comandos como /start seguem o caminho de sempre. */
    public boolean aceita(String texto) {
        return agente.ativo() && texto != null && !texto.isBlank() && !texto.startsWith("/");
    }

    public void receber(long chatId, String telefone, String texto) {
        if (texto.length() > TAMANHO_MAXIMO) {
            telegram.enviarMensagem(chatId, MENSAGEM_LONGA);
            return;
        }
        try {
            // A mesma conversa cai sempre na mesma fila, de uma thread só: as respostas saem em ordem.
            filas.get(Math.floorMod(Long.hashCode(chatId), FILAS)).execute(() -> responder(chatId, telefone, texto));
        } catch (RejectedExecutionException e) {
            telegram.enviarMensagem(chatId, OCUPADO);
        }
    }

    private void responder(long chatId, String telefone, String texto) {
        try {
            telegram.mostrarDigitando(chatId);
            agente.responder(telefone, texto).ifPresent(resposta -> telegram.enviarMensagem(chatId, resposta));
        } catch (RestClientException e) {
            // Só o nome da exceção: a mensagem traz a URL, e a URL traz o token do bot.
            log.warn("Falha ao responder a conversa pelo Telegram ({})", e.getClass().getSimpleName());
        }
    }

    /** Ao desligar, dá alguns segundos pras respostas em andamento. */
    @Override
    public void destroy() throws InterruptedException {
        filas.forEach(ThreadPoolExecutor::shutdown);
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        for (ThreadPoolExecutor fila : filas) {
            if (!fila.awaitTermination(limite - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                fila.shutdownNow();
            }
        }
    }
}
