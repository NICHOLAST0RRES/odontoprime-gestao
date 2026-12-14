/**
 * Módulo de relacionamento com o paciente: recebe os eventos de consulta do Atendimento e cuida
 * das notificações. Nos próximos passos ganha a política de lembretes, o canal Telegram,
 * a confirmação de presença e o agente de IA.
 */
@ApplicationModule(displayName = "Relacionamento com o paciente", allowedDependencies = "mensageria")
package com.odontoprime.gestao.relacionamento;

import org.springframework.modulith.ApplicationModule;
