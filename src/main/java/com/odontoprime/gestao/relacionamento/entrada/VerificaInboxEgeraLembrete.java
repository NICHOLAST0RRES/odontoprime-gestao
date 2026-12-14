package com.odontoprime.gestao.relacionamento.entrada;


import com.odontoprime.gestao.relacionamento.atendimento.ConsultaAgendada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaCancelada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaReagendada;
import com.odontoprime.gestao.relacionamento.lembretes.AgendaDeLembretes;
import com.odontoprime.gestao.relacionamento.lembretes.DadosDaConsulta;
import com.odontoprime.gestao.relacionamento.processamento.RegistroDeEventos;
import com.odontoprime.gestao.relacionamento.processamento.RegistroDeEventos.Resultado;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerificaInboxEgeraLembrete {


private final RegistroDeEventos registro;
private final AgendaDeLembretes agenda;

public VerificaInboxEgeraLembrete(RegistroDeEventos registro, AgendaDeLembretes agenda) {
    this.registro = registro;
    this.agenda = agenda;
}

    @Transactional
    public RegistroDeEventos.Resultado aoAgendar(ConsultaAgendada evento, Message mensagem) {
        RegistroDeEventos.Resultado resultado = registro.registrar(mensagem, "ConsultaAgendada",
                evento.consultaId(), evento.ocorridoEm(), true);
        if (resultado == RegistroDeEventos.Resultado.REGISTRADO) {
            agenda.agendar(new DadosDaConsulta(evento.consultaId(), evento.pacienteNome(),
                    evento.pacienteTelefone(), evento.profissionalNome(), evento.dataHora()));
        }
        return resultado;
    }

    @Transactional
    public Resultado aoReagendar(ConsultaReagendada evento, Message mensagem) {
        Resultado resultado = registro.registrar(mensagem, "ConsultaReagendada",
                evento.consultaId(), evento.ocorridoEm(), true);
        if (resultado == Resultado.REGISTRADO) {
            agenda.agendar(new DadosDaConsulta(evento.consultaId(), evento.pacienteNome(),
                    evento.pacienteTelefone(), evento.profissionalNome(), evento.dataHoraNova()));
        }
        return resultado;
    }

    @Transactional
    public Resultado aoCancelar(ConsultaCancelada evento, Message mensagem) {
        Resultado resultado = registro.registrar(mensagem, "ConsultaCancelada",
                evento.consultaId(), evento.ocorridoEm(), true);
        if (resultado == Resultado.REGISTRADO) {
            agenda.cancelar(evento.consultaId());
        }
        return resultado;
    }
}
