package com.odontoprime.gestao.agente.conversa;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * As últimas mensagens de cada conversa, no Redis. O modelo não lembra de nada entre uma chamada
 * e outra: quem guarda e reenvia o histórico é a aplicação.
 */
@Component
public class MemoriaDaConversa {

    /** Cinco perguntas e cinco respostas: dá contexto sem encarecer cada chamada. */
    static final int MENSAGENS = 10;
    static final Duration VALIDADE = Duration.ofMinutes(30);

    private static final String PACIENTE = "P:";
    private static final String AGENTE = "A:";

    // Num script só, pra nunca sobrar metade de uma troca nem uma conversa sem prazo pra sumir.
    private static final RedisScript<Long> GUARDAR = new DefaultRedisScript<>("""
            redis.call('RPUSH', KEYS[1], ARGV[1], ARGV[2])
            redis.call('LTRIM', KEYS[1], -tonumber(ARGV[3]), -1)
            return redis.call('EXPIRE', KEYS[1], ARGV[4])
            """, Long.class);

    private final StringRedisTemplate redis;

    public MemoriaDaConversa(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Da mais antiga pra mais nova. Vazia quando a conversa é nova ou ficou parada. */
    public List<Message> historico(String telefone) {
        List<String> guardadas = redis.opsForList().range(chave(telefone), 0, -1);
        return guardadas == null ? List.of() : guardadas.stream().map(MemoriaDaConversa::ler).toList();
    }

    /** Guarda a pergunta e a resposta juntas e renova o prazo da conversa. */
    public void guardar(String telefone, String pergunta, String resposta) {
        redis.execute(GUARDAR, List.of(chave(telefone)), PACIENTE + pergunta, AGENTE + resposta,
                String.valueOf(MENSAGENS), String.valueOf(VALIDADE.toSeconds()));
    }

    static String chave(String telefone) {
        return "agente:conversa:" + telefone;
    }

    private static Message ler(String guardada) {
        String texto = guardada.substring(PACIENTE.length());
        return guardada.startsWith(PACIENTE) ? new UserMessage(texto) : new AssistantMessage(texto);
    }
}
