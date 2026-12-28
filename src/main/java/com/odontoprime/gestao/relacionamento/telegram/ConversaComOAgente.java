package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.agente.AgenteDaClinica;
import com.odontoprime.gestao.agente.ConfirmacaoDoPedido;
import com.odontoprime.gestao.agente.RespostaDoAgente;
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
    private final ConfirmacaoDoPedido confirmacao;
    private final ClienteTelegram telegram;
    private final List<ThreadPoolExecutor> filas;

    public ConversaComOAgente(AgenteDaClinica agente, ConfirmacaoDoPedido confirmacao, ClienteTelegram telegram) {
        this.agente = agente;
        this.confirmacao = confirmacao;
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
        if (!enfileirar(chatId, () -> agente.responder(telefone, texto).ifPresent(resposta -> enviar(chatId, resposta)))) {
            telegram.enviarMensagem(chatId, OCUPADO);
        }
    }

    /** O toque no botão de um pedido. Devolve false se a fila está cheia: nada foi feito, e dá pra tocar de novo. */
    public boolean receberToque(long chatId, String telefone, String pedidoId, boolean confirmou) {
        return enfileirar(chatId, () -> telegram.enviarMensagem(chatId, confirmou
                ? confirmacao.confirmar(telefone, pedidoId)
                : confirmacao.desistir(telefone, pedidoId)));
    }

    // A mesma conversa cai sempre na mesma fila, de uma thread só: mensagens e toques são tratados em ordem.
    private boolean enfileirar(long chatId, Runnable tarefa) {
        try {
            filas.get(Math.floorMod(Long.hashCode(chatId), FILAS)).execute(() -> tratar(chatId, tarefa));
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    private void enviar(long chatId, RespostaDoAgente resposta) {
        if (resposta.pedidoPendente().isPresent()) {
            telegram.enviarComBotoes(chatId, resposta.texto(), BotoesDoPedido.para(resposta.pedidoPendente().get()));
        } else {
            telegram.enviarMensagem(chatId, resposta.texto());
        }
    }

    private void tratar(long chatId, Runnable tarefa) {
        try {
            mostrarDigitando(chatId);
            tarefa.run();
        } catch (RestClientException e) {
            // Só o nome da exceção: a mensagem traz a URL, e a URL traz o token do bot.
            log.warn("Falha ao responder a conversa pelo Telegram ({})", e.getClass().getSimpleName());
        }
    }

    // É só um enfeite: se falhar, a resposta (ou a confirmação que o paciente já tocou) segue.
    private void mostrarDigitando(long chatId) {
        try {
            telegram.mostrarDigitando(chatId);
        } catch (RestClientException e) {
            log.debug("Não deu pra mostrar o digitando ({})", e.getClass().getSimpleName());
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
