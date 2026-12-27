package com.odontoprime.gestao;


import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "gestao.lembretes.atraso-inicial=PT24H",
        "gestao.telegram.token=",
        "gestao.atendimento.chave=",   // agente desligado, mesmo com CHAVE_DO_GESTAO no terminal
        "gestao.eventos.intervalo-do-reenvio=PT24H"})
@Import(InfraDeTeste.class)
public abstract class TesteDeIntegracao {

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    // Nenhum teste fala com o Telegram de verdade. Fica na base pra todos compartilharem o mesmo contexto.
    @MockitoBean
    protected ClienteTelegram telegram;

    @Autowired
    protected RelogioDeTeste relogio;

    @BeforeEach
    void comecarDoZero() {
        relogio.voltarAoInicio();
        jdbc.execute("truncate table event_publication, confirmacoes, contatos_telegram, lembretes, notificacoes, mensagens_processadas, ultimo_evento_por_consulta");
        redis.execute((RedisCallback<Object>) conexao -> {
            conexao.serverCommands().flushAll();
            return null;
        });
    }

    protected int contar(String tabela) {
        Integer total = jdbc.queryForObject("select count(*) from " + tabela, Integer.class);
        return total == null ? 0 : total;
    }
}
