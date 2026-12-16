-- O lembrete de 2h antes deixou de ser reserva pra quem marcou tarde e passou a valer pra todos.
update lembretes set tipo = 'DUAS_HORAS' where tipo = 'RESERVA';

update notificacoes
set evento = jsonb_set(evento, '{lembrete}', '"DUAS_HORAS"')
where tipo = 'LembreteDeConsulta' and evento->>'lembrete' = 'RESERVA';

-- Agora são até dois lembretes por consulta, mas nunca dois do mesmo tipo esperando para sair.
drop index ux_lembretes_um_agendado_por_consulta;

create unique index ux_lembretes_um_agendado_por_tipo
    on lembretes (consulta_id, tipo) where status = 'AGENDADO';