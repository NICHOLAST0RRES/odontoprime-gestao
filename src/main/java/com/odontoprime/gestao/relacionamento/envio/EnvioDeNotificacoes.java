package com.odontoprime.gestao.relacionamento.envio;

import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.ClienteTelegram;
import com.odontoprime.gestao.relacionamento.telegram.PropriedadesDoTelegram;
import com.odontoprime.gestao.relacionamento.telegram.Telefones;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class EnvioDeNotificacoes {

    private static final Logger log = LoggerFactory.getLogger(EnvioDeNotificacoes.class);

    static final int TAMANHO_DO_LOTE = 20;
    static final int MAXIMO_DE_TENTATIVAS = 5;
    private static final int LIMITE_DE_ENVIO = 429;

    private final JdbcTemplate jdbc;
    private final ClienteTelegram telegram;
    private final TextosDasNotificacoes textos;
    private final PropriedadesDoTelegram propriedades;
    private final Clock relogio;

    public EnvioDeNotificacoes(JdbcTemplate jdbc, ClienteTelegram telegram, TextosDasNotificacoes textos,
                               PropriedadesDoTelegram propriedades, Clock relogio) {
        this.jdbc = jdbc;
        this.telegram = telegram;
        this.textos = textos;
        this.propriedades = propriedades;
        this.relogio = relogio;
    }

    @Scheduled(fixedDelayString = "${gestao.telegram.intervalo-do-envio:PT10S}",
            initialDelayString = "${gestao.telegram.atraso-inicial:PT30S}")
    void aoPassarOIntervalo() {
        if (!propriedades.ativo()) {
            return; // canal desligado: as notificações esperam como PENDENTE
        }
        int enviadas = enviarPendentes();
        if (enviadas > 0) {
            log.info("{} notificação(ões) enviada(s) pelo Telegram", enviadas);
        }
    }

    /** Processa um lote de pendentes e devolve quantas foram enviadas. */
    public int enviarPendentes() {
        OffsetDateTime agora = OffsetDateTime.now(relogio);

        // Cada tipo de evento guarda a data da consulta num campo: o coalesce junta os três.
        List<NotificacaoPendente> lote = jdbc.query("""
                select n.id, n.tipo, n.tentativas,
                       n.evento->>'pacienteNome'      as paciente_nome,
                       n.evento->>'pacienteTelefone'  as paciente_telefone,
                       n.evento->>'profissionalNome'  as profissional_nome,
                       n.evento->>'lembrete'          as lembrete,
                       coalesce(n.evento->>'dataHora', n.evento->>'dataHoraNova', n.evento->>'dataHoraOriginal') as data_hora,
                       n.evento->>'dataHoraAnterior'  as data_hora_anterior,
                       c.resposta
                from notificacoes n
                left join confirmacoes c
                       on n.tipo = 'LembreteDeConsulta'
                      and c.consulta_id = n.consulta_id
                      and c.data_hora_consulta = (n.evento->>'dataHora')::timestamptz
                where n.status = 'PENDENTE'
                order by n.criada_em
                limit ?
                """, EnvioDeNotificacoes::mapear, TAMANHO_DO_LOTE);

        int enviadas = 0;
        for (NotificacaoPendente notificacao : lote) {
            if (processar(notificacao, agora)) {
                enviadas++;
            }
        }
        return enviadas;
    }

    private boolean processar(NotificacaoPendente n, OffsetDateTime agora) {
        if (n.dataHora() != null && n.dataHora().isBefore(agora)) {
            mudarStatus(n.id(), "EXPIRADA");
            return false;
        }

        if (n.ehLembreteDeDuasHoras() && n.resposta() == RespostaDoPaciente.REMARCACAO) {
            mudarStatus(n.id(), "DISPENSADA"); // o paciente já disse que não vem nesse horário
            return false;
        }

        Optional<Long> chatId = Telefones.normalizar(n.pacienteTelefone()).flatMap(this::chatDoTelefone);
        if (chatId.isEmpty()) {
            mudarStatus(n.id(), "SEM_CANAL");
            return false;
        }

        String texto;
        try {
            texto = textos.montar(n);
        } catch (RuntimeException e) {
            log.warn("Notificação {} sem texto possível: {}", n.id(), e.getMessage());
            mudarStatus(n.id(), "FALHOU");
            return false;
        }

        try {
            if (n.pedeResposta()) {
                telegram.enviarComBotoes(chatId.get(), texto, BotoesDoLembrete.para(n.id()));
            } else {
                telegram.enviarMensagem(chatId.get(), texto);
            }
            // O chat_id fica guardado: um toque nos botões só vale se vier dessa conversa.
            jdbc.update("update notificacoes set status = 'ENVIADA', enviada_em = ?, chat_id = ? where id = ?",
                    agora, chatId.get(), n.id());
            return true;
        } catch (HttpClientErrorException e) {
            int codigo = e.getStatusCode().value();
            if (codigo == LIMITE_DE_ENVIO) {
                registrarTentativa(n.id());
            } else {
                // 4xx: bot bloqueado (403), conversa inexistente (400)... repetir não adianta.
                log.warn("Telegram recusou a notificação {} (HTTP {})", n.id(), codigo);
                jdbc.update("update notificacoes set status = 'FALHOU', tentativas = tentativas + 1 where id = ?", n.id());
            }
        } catch (RestClientException e) {
            // Só o nome da exceção: a mensagem pode trazer a URL, que traz o token.
            log.warn("Falha temporária ao enviar a notificação {} ({})", n.id(), e.getClass().getSimpleName());
            registrarTentativa(n.id());
        }
        return false;
    }

    /** Soma uma tentativa e desiste quando chega no máximo. */
    private void registrarTentativa(UUID id) {
        jdbc.update("""
                update notificacoes
                set tentativas = tentativas + 1,
                    status = case when tentativas + 1 >= ? then 'FALHOU' else status end
                where id = ?
                """, MAXIMO_DE_TENTATIVAS, id);
    }

    private void mudarStatus(UUID id, String status) {
        jdbc.update("update notificacoes set status = ? where id = ?", status, id);
    }

    private Optional<Long> chatDoTelefone(String telefone) {
        return jdbc.query("select chat_id from contatos_telegram where telefone = ?",
                (rs, linha) -> rs.getLong(1), telefone).stream().findFirst();
    }

    private static NotificacaoPendente mapear(ResultSet rs, int linha) throws SQLException {
        return new NotificacaoPendente(
                rs.getObject("id", UUID.class),
                rs.getString("tipo"),
                rs.getInt("tentativas"),
                rs.getString("paciente_nome"),
                rs.getString("paciente_telefone"),
                rs.getString("profissional_nome"),
                rs.getString("lembrete"),
                instante(rs.getString("data_hora")),
                instante(rs.getString("data_hora_anterior")),
                rs.getString("resposta") == null ? null : RespostaDoPaciente.valueOf(rs.getString("resposta")));

    }

    private static OffsetDateTime instante(String texto) {
        return texto == null ? null : OffsetDateTime.parse(texto);
    }
}
