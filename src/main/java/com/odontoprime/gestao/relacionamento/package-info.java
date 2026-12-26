/**
 * Módulo de relacionamento com o paciente: recebe os eventos de consulta do Atendimento,
 * calcula e dispara os lembretes, entrega as notificações pelo Telegram, registra a resposta
 * do paciente e leva as perguntas dele ao agente de IA.
 */
@ApplicationModule(displayName = "Relacionamento com o paciente", allowedDependencies = {"mensageria", "agente"})
package com.odontoprime.gestao.relacionamento;

import org.springframework.modulith.ApplicationModule;
