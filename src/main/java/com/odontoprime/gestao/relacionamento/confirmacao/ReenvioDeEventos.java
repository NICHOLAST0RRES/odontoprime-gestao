package com.odontoprime.gestao.relacionamento.confirmacao;

import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;


import org.springframework.stereotype.Component;

@Component
 class ReenvioDeEventos {

    static final Duration IDADE_MINIMA = Duration.ofMinutes(1);

    private final IncompleteEventPublications incompletos;

    ReenvioDeEventos(IncompleteEventPublications incompletos) {
        this.incompletos = incompletos;
    }

    @Scheduled(fixedDelayString = "${gestao.eventos.intervalo-do-reenvio:PT1M}",
            initialDelayString = "${gestao.eventos.intervalo-do-reenvio:PT1M}")
    void reenviar() {
        incompletos.resubmitIncompletePublicationsOlderThan(IDADE_MINIMA);
    }

}
