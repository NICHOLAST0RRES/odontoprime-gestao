package com.odontoprime.gestao.mensageria;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Infraestrutura de mensageria compartilhada pelos módulos: o event bus entre o Atendimento (.NET)
 * e o Gestão, e o conversor JSON das mensagens. Cada módulo declara as próprias filas e bindings.
 */
@Configuration
public class MensageriaConfig {

    /** Exchange topic onde os dois sistemas publicam os eventos de integração. */
    public static final String EXCHANGE = "clinica.eventos";

    @Bean
    public TopicExchange eventosExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
