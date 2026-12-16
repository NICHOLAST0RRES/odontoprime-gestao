/**
 * Módulo de relacionamento com o paciente: recebe os eventos de consulta do Atendimento,
 * calcula e dispara os lembretes e entrega as notificações pelo Telegram. Nos próximos
 * passos ganha a confirmação de presença e o agente de IA.
 */
@ApplicationModule(displayName = "Relacionamento com o paciente", allowedDependencies = "mensageria")
package com.odontoprime.gestao.relacionamento;

import org.springframework.modulith.ApplicationModule;
