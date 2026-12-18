package com.odontoprime.gestao.relacionamento.confirmacao;

import org.springframework.modulith.events.Externalized;

import java.time.OffsetDateTime;
import java.util.UUID;

@Externalized("clinica.eventos::cancelamento.solicitado")
public record CancelamentoSolicitado(UUID eventoId, UUID consultaId, OffsetDateTime dataHora, OffsetDateTime ocorridoEm) {
}
