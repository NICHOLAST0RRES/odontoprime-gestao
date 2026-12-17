alter table notificacoes add column chat_id bigint;

-- A resposta do paciente ao lembrete. A chave inclui o horário: remarcar pede uma confirmação nova.
create table confirmacoes (
    consulta_id         uuid        not null,
    data_hora_consulta  timestamptz not null,
    resposta            varchar(20) not null,   -- CONFIRMADA ou REMARCACAO
    notificacao_id      uuid        not null references notificacoes (id),
    respondida_em       timestamptz not null,
    primary key (consulta_id, data_hora_consulta)
);