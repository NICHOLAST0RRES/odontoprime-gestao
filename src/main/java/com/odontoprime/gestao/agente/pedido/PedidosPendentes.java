package com.odontoprime.gestao.agente.pedido;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Os pedidos à espera do toque, no Redis: um por paciente, com prazo curto. Um novo substitui o anterior. */
@Component
public class PedidosPendentes {

    static final Duration VALIDADE = Duration.ofMinutes(10);

    // Confere o id e apaga num script só: dois toques seguidos não conseguem levar o mesmo pedido,
    // e o botão de um pedido substituído não leva o novo.
    private static final RedisScript<String> RETIRAR = new DefaultRedisScript<>("""
            local guardado = redis.call('GET', KEYS[1])
            if guardado and string.sub(guardado, 1, string.len(ARGV[1])) == ARGV[1] then
                redis.call('DEL', KEYS[1])
                return guardado
            end
            return nil
            """, String.class);

    private final StringRedisTemplate redis;
    private final JsonMapper json = JsonMapper.builder().build();

    public PedidosPendentes(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void guardar(String telefone, PedidoPendente pedido) {
        redis.opsForValue().set(chave(telefone), inicio(pedido.id()) + json.writeValueAsString(pedido), VALIDADE);
    }

    /** Entrega o pedido uma única vez. Vazio se expirou, já foi respondido ou foi substituído. */
    public Optional<PedidoPendente> retirar(String telefone, String pedidoId) {
        String guardado = redis.execute(RETIRAR, List.of(chave(telefone)), inicio(pedidoId));
        return Optional.ofNullable(guardado)
                .map(texto -> json.readValue(texto.substring(inicio(pedidoId).length()), PedidoPendente.class));
    }

    static String chave(String telefone) {
        return "agente:pedido:" + telefone;
    }

    private static String inicio(String pedidoId) {
        return pedidoId + "|";
    }
}
