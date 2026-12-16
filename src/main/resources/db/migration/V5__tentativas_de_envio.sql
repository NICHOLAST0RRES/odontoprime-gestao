-- Conta as tentativas pra desistir de uma notificação que nunca sai.
alter table notificacoes add column tentativas int not null default 0;