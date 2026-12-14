/**
 * Módulo de mensageria: o que é comum a todos os módulos na conversa com o RabbitMQ.
 * Não conhece nenhum módulo de negócio; são eles que dependem dele.
 */
@ApplicationModule(displayName = "Mensageria")
package com.odontoprime.gestao.mensageria;

import org.springframework.modulith.ApplicationModule;
