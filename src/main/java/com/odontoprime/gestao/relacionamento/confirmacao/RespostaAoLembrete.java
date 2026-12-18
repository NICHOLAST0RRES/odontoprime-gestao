package com.odontoprime.gestao.relacionamento.confirmacao;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Registra a resposta do paciente a um lembrete. Não conhece o Telegram: recebe o id da
 * notificação, a conversa de onde veio o toque e a resposta, e devolve o desfecho.
 */
@Service
public class RespostaAoLembrete {

    private final JdbcTemplate jdbc;
    private final Clock relogio;
    private final ApplicationEventPublisher eventos;


    public RespostaAoLembrete(JdbcTemplate jdbc, Clock relogio, ApplicationEventPublisher evento) {
        this.jdbc = jdbc;
        this.relogio = relogio;
        this.eventos = evento;
    }

    @Transactional
    public Desfecho registrar(UUID notificacaoId, long chatId, RespostaDoPaciente resposta) {
        List<LembreteEnviado> lembretes = jdbc.query("""
                select consulta_id, evento->>'dataHora' as data_hora
                from notificacoes
                where id = ? and tipo = 'LembreteDeConsulta' and chat_id = ?
                """, (rs, linha) -> new LembreteEnviado(
                        rs.getObject("consulta_id", UUID.class),
                        OffsetDateTime.parse(rs.getString("data_hora"))),
                notificacaoId, chatId);
        if (lembretes.isEmpty()) {
            return Desfecho.NAO_ENCONTRADA; // não existe, não é lembrete ou não foi pra essa conversa
        }
        LembreteEnviado lembrete = lembretes.get(0);

        if (!consultaContinuaNoMesmoHorario(lembrete)) {
            return Desfecho.CONSULTA_MUDOU;
        }

        int gravadas = jdbc.update("""
                insert into confirmacoes (consulta_id, data_hora_consulta, resposta, notificacao_id, respondida_em)
                values (?, ?, ?, ?, ?)
                on conflict (consulta_id, data_hora_consulta) do nothing
                """, lembrete.consultaId(), lembrete.dataHora(), resposta.name(), notificacaoId,
                OffsetDateTime.now(relogio));
        return gravadas == 1 ? Desfecho.REGISTRADA : Desfecho.JA_RESPONDIDA;
    }

    /**
     * O último evento aplicado pelo Inbox diz como a consulta está agora: cancelada,
     * ou marcada pro horário do evento (o novo, se foi remarcada).
     */
    private boolean consultaContinuaNoMesmoHorario(LembreteEnviado lembrete) {
        List<String> horarioAtual = jdbc.query("""
                select coalesce(n.evento->>'dataHoraNova', n.evento->>'dataHora') as data_hora
                from ultimo_evento_por_consulta u
                join notificacoes n on n.consulta_id = u.consulta_id and n.tipo = u.tipo
                where u.consulta_id = ? and u.tipo <> 'ConsultaCancelada'
                order by n.criada_em desc
                limit 1
                """, (rs, linha) -> rs.getString("data_hora"), lembrete.consultaId());

        return !horarioAtual.isEmpty()
                && horarioAtual.get(0) != null
                && OffsetDateTime.parse(horarioAtual.get(0)).isEqual(lembrete.dataHora());
    }

    private record LembreteEnviado(UUID consultaId, OffsetDateTime dataHora) {
    }
}
