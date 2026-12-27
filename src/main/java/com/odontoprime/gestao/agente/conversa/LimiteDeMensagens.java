package com.odontoprime.gestao.agente.conversa;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Limita as mensagens que chegam ao modelo, com janelas fixas no Redis. O limite por paciente impede
 * que uma pessoa gaste a cota de todos; o global mantém a soma dentro da cota do Bedrock.
 */
@Component
@EnableConfigurationProperties(LimitesDoAgente.class)
public class LimiteDeMensagens {

    // INCR e EXPIRE num script só: se fossem separados, uma queda entre os dois deixaria o contador
    // sem prazo, e o paciente bloqueado pra sempre. Devolve o valor do contador.
    private static final RedisScript<Long> CONTAR = new DefaultRedisScript<>("""
            local total = redis.call('INCR', KEYS[1])
            if total == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return total
            """, Long.class);

    private static final long UM_MINUTO = 60;
    private static final long UM_DIA = 24 * 60 * 60;

    private final StringRedisTemplate redis;
    private final LimitesDoAgente limites;

    public LimiteDeMensagens(StringRedisTemplate redis, LimitesDoAgente limites) {
        this.redis = redis;
        this.limites = limites;
    }

    public Decisao avaliar(String telefone) {
        // Quem passa do limite do minuto não gasta o do dia.
        long noMinuto = contar("agente:limite:minuto:" + telefone, UM_MINUTO);
        if (noMinuto > limites.porMinuto()) {
            return noMinuto == limites.porMinuto() + 1 ? Decisao.AVISAR_MINUTO : Decisao.IGNORAR;
        }
        long noDia = contar("agente:limite:dia:" + telefone, UM_DIA);
        if (noDia > limites.porDia()) {
            return noDia == limites.porDia() + 1 ? Decisao.AVISAR_DIA : Decisao.IGNORAR;
        }
        // O global vem por último: mensagem já barrada não gasta a vaga dos outros pacientes.
        long deTodos = contar("agente:limite:global", UM_MINUTO);
        return deTodos > limites.globalPorMinuto() ? Decisao.OCUPADO : Decisao.LIBERADA;
    }

    private long contar(String chave, long segundos) {
        Long total = redis.execute(CONTAR, List.of(chave), String.valueOf(segundos));
        if (total == null) {
            throw new IllegalStateException("O Redis não devolveu o contador");
        }
        return total;
    }
}
