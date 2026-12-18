package com.odontoprime.gestao.relacionamento.confirmacao;

import org.springframework.modulith.events.Externalized;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * O paciente confirmou que vem à consulta. Publicado no clinica.eventos com a routing key
 * presenca.confirmada. O eventoId não muda entre reenvios: é a chave de idempotência do Inbox do Atendimento.
 */

@Externalized("clinica.eventos::remarcacao.solicitada")
public record RemarcacaoSolicitada(UUID eventoId, UUID consultaId, OffsetDateTime dataHora, OffsetDateTime ocorridoEm) {
}
