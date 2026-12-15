create table contatos_telegram (
    telefone      varchar(13) primary key,  -- só dígitos: 55 + DDD + número
    chat_id       bigint      not null,
    vinculado_em  timestamptz not null
);