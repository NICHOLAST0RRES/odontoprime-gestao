create table lembretes (
    id                  uuid primary key,
    consulta_id         uuid not null,
    tipo                varchar(20) not null,
    enviar_em           timestamptz not null,
    status              varchar(20) not null,
    paciente_nome       varchar(200) not null,
    paciente_telefone   varchar(30),
    profissional_nome   varchar(200),
    data_hora_consulta  timestamptz not null,
    criado_em           timestamptz not null,
    enviado_em          timestamptz
);

-- No máximo um lembrete esperando para sair por consulta.
create unique index ux_lembretes_um_agendado_por_consulta
    on lembretes (consulta_id) where status = 'AGENDADO';

-- O disparo só olha os que estão esperando, em ordem de horário.
create index ix_lembretes_a_disparar
    on lembretes (enviar_em) where status = 'AGENDADO';

-- Lembretes viram notificações geradas aqui dentro, sem mensagem do RabbitMQ por trás.
alter table notificacoes alter column message_id drop not null;