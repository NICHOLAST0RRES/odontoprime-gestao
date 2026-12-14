package com.odontoprime.gestao.relacionamento.lembretes;


import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;


// o job que acorda a cada minuto e dispara os lembretes vencidos.
@Component
public class DisparoDeLembretes {


        private static final Logger log = LoggerFactory.getLogger(DisparoDeLembretes.class);
        private static final int TAMANHO_DO_LOTE = 50;

        private final JdbcTemplate jdbc;
        private final Clock relogio;

        public DisparoDeLembretes(JdbcTemplate jdbc, Clock relogio) {
            this.jdbc = jdbc;
            this.relogio = relogio;
        }

        @Scheduled(fixedDelayString = "${gestao.lembretes.intervalo-do-disparo:PT1M}",
                initialDelayString = "${gestao.lembretes.atraso-inicial:PT1M}")
        void aoPassarOIntervalo() {
            int disparados = disparar();
            if (disparados > 0) {
                log.info("{} lembrete(s) disparado(s)", disparados);
            }
        }

        /** Dispara os lembretes vencidos e devolve quantos saíram. */
        @Transactional
        public int disparar() {
            OffsetDateTime agora = OffsetDateTime.now(relogio);

            // Um comando só: escolhe os vencidos, marca como enviados e cria as notificações.
            return jdbc.update("""
                with vencidos as (
                    select id from lembretes
                    where status = 'AGENDADO' and enviar_em <= ?
                    order by enviar_em
                    limit ?
                    for update skip locked
                ),
                enviados as (
                    update lembretes l
                    set status = 'ENVIADO', enviado_em = ?
                    from vencidos v
                    where l.id = v.id
                    returning l.consulta_id, l.tipo, l.paciente_nome, l.paciente_telefone,
                              l.profissional_nome, l.data_hora_consulta
                )
                insert into notificacoes (id, message_id, consulta_id, tipo, evento, status, criada_em)
                select gen_random_uuid(), null, consulta_id, 'LembreteDeConsulta',
                       jsonb_build_object('lembrete', tipo,
                                          'pacienteNome', paciente_nome,
                                          'pacienteTelefone', paciente_telefone,
                                          'profissionalNome', profissional_nome,
                                          'dataHora', data_hora_consulta),
                       'PENDENTE', ?
                from enviados
                """, agora, TAMANHO_DO_LOTE, agora, agora);
        }
}
