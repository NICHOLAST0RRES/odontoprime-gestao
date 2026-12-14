package com.odontoprime.gestao.relacionamento.entrada;

import com.odontoprime.gestao.relacionamento.atendimento.ConsultaAgendada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaCancelada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaReagendada;
import com.odontoprime.gestao.relacionamento.processamento.RegistroDeEventos.Resultado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class ConsultaListener {
    private static final Logger log = LoggerFactory.getLogger(ConsultaListener.class);

    private final VerificaInboxEgeraLembrete v;

    public ConsultaListener(VerificaInboxEgeraLembrete v) {
        this.v = v;
    }

    @RabbitListener(queues = FilasDoRelacionamento.FILA_AGENDADA)
    public void aoAgendar(ConsultaAgendada evento, Message mensagem) {
        registrarNoLog(v.aoAgendar(evento, mensagem), "ConsultaAgendada", evento.consultaId(), mensagem);
    }

    @RabbitListener(queues = FilasDoRelacionamento.FILA_REAGENDADA)
    public void aoReagendar(ConsultaReagendada evento, Message mensagem) {
        registrarNoLog(v.aoReagendar(evento, mensagem), "ConsultaReagendada", evento.consultaId(), mensagem);
    }

    @RabbitListener(queues = FilasDoRelacionamento.FILA_CANCELADA)
    public void aoCancelar(ConsultaCancelada evento, Message mensagem) {
        registrarNoLog(v.aoCancelar(evento, mensagem), "ConsultaCancelada", evento.consultaId(), mensagem);
    }

    private void registrarNoLog(Resultado resultado, String tipo, UUID consultaId, Message mensagem) {
        String messageId = mensagem.getMessageProperties().getMessageId();
        switch (resultado) {
            case REGISTRADO -> log.info("{} da consulta {} registrado (mensagem {})", tipo, consultaId, messageId);
            case REPETIDO   -> log.info("Mensagem {} repetida, ignorada", messageId);
            case OBSOLETO   -> log.info("{} da consulta {} é mais antigo que o último processado, ignorado (mensagem {})",
                    tipo, consultaId, messageId);
        }
    }
}