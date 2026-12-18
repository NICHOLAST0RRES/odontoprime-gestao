package com.odontoprime.gestao.relacionamento.lembretes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class AgendaDeLembretes {

    private final JdbcTemplate jdbc;
    private final PoliticaDeLembretes politica;
    private final Clock relogio;

    public AgendaDeLembretes(JdbcTemplate jdbc, PoliticaDeLembretes politica, Clock relogio) {
        this.jdbc = jdbc;
        this.politica = politica;
        this.relogio = relogio;
    }

    /** Agenda o lembrete da consulta. Se já havia um esperando (reagendamento), ele é cancelado antes. */
    @Transactional
    public void agendar(DadosDaConsulta consulta) {
        cancelar(consulta.consultaId());

        for (LembreteCalculado lembrete : politica.calcular(consulta.dataHora(), relogio.instant())) {
            jdbc.update("""
                    insert into lembretes (id, consulta_id, tipo, enviar_em, status, paciente_nome,
                                           paciente_telefone, profissional_nome, data_hora_consulta, criado_em)
                    values (?, ?, ?, ?, 'AGENDADO', ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(), consulta.consultaId(), lembrete.tipo().name(), lembrete.enviarEm(),
                    consulta.pacienteNome(), consulta.pacienteTelefone(), consulta.profissionalNome(),
                    consulta.dataHora(), OffsetDateTime.now(relogio));
        }
    }

    @Transactional
    public void cancelar(UUID consultaId) {
        jdbc.update("""
                update lembretes set status = 'CANCELADO'
                where consulta_id = ? and status = 'AGENDADO'
                """, consultaId);
    }
}
