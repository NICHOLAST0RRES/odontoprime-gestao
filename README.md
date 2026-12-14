# OdontoPrime Gestão

Sistema Java do [OdontoPrime](https://github.com/NICHOLAST0RRES/OdontoPrime). O OdontoPrime tem dois sistemas, um por stack, que conversam por eventos no RabbitMQ:

- **Atendimento (.NET 10):** cadastro, agenda, consultas, servidor MCP e telas da recepção.
- **Gestão (este repositório, Java 17 com Spring Boot 4):** relacionamento com o paciente e, na próxima fase, o financeiro.

O Gestão é um **monólito modular** com o [Spring Modulith](https://spring.io/projects/spring-modulith): cada área de negócio é um módulo com fronteira verificada por teste. Um módulo pode virar um serviço separado no dia em que houver motivo, sem reescrever a regra de negócio.

> [!NOTE]
> Este repositório nasceu como `ms-notificacao-clinica`, o consumidor de eventos da Fase 1. O código de notificação, o Inbox idempotente, o retry e a DLQ continuam aqui, agora dentro do módulo `relacionamento`.

## Módulos

| Módulo | Situação | Responsabilidade |
|---|---|---|
| `mensageria` | pronto | O que é comum na conversa com o RabbitMQ: o exchange `clinica.eventos` e o conversor JSON |
| `relacionamento` | em construção (Fase 4) | Recebe os eventos de consulta do Atendimento e registra as notificações. Vai ganhar a política de lembretes, o canal Telegram, a confirmação de presença e o agente de IA |
| `financeiro` | Fase 5 | Orçamentos, cobranças e pagamentos |

```
src/main/java/com/odontoprime/gestao/
├── GestaoApplication.java
├── mensageria/                     # módulo: infraestrutura de mensageria compartilhada
│   └── MensageriaConfig.java
└── relacionamento/                 # módulo: relacionamento com o paciente
    ├── atendimento/                # eventos recebidos do Atendimento (.NET)
    ├── entrada/                    # filas, bindings e listener do RabbitMQ
    └── processamento/              # Inbox: idempotência, ordem e registro da notificação
```

No Spring Modulith, o pacote raiz de cada módulo é a sua API pública, e os subpacotes são internos. O `ModularidadeTest` falha se um módulo usar a classe interna de outro, se depender de um módulo que não declarou ou se dois módulos formarem um ciclo.

## Eventos consumidos

Publicados pelo Atendimento no exchange topic `clinica.eventos`, em JSON camelCase.

| Routing key | Record | Disparado por |
|---|---|---|
| `consulta.agendada` | `ConsultaAgendada` | Criação da consulta |
| `consulta.cancelada` | `ConsultaCancelada` | Cancelamento |
| `consulta.reagendada` | `ConsultaReagendada` | Mudança de horário |
| `lembrete.gerado` | `LembreteDeConsulta` | Véspera da consulta |

Os eventos levam nome e telefone do paciente. É duplicação deliberada: o Gestão funciona sem acessar o banco do Atendimento.

## Mensageria

### Convenção de nomes

| Elemento | Formato | Exemplo |
|---|---|---|
| Exchange | `sistema.eventos` | `clinica.eventos` |
| Routing key | `entidade.evento` | `consulta.agendada` |
| Fila | `sistema.consumidor.entidade.evento` | `clinica.notificacao.consulta.agendada` |

A fila carrega um nível a mais porque **a fila pertence ao consumidor**, não ao produtor. Outro consumidor dos mesmos eventos declara a própria fila sem colidir.

### Uma fila por tipo de evento

Cada fila tem um binding com a routing key **exata**. Uma fila única com `consulta.*` entregaria formatos diferentes ao mesmo método, e o Jackson preencheria o que casa e deixaria o resto nulo, sem lançar exceção. A garantia de tipo vem da topologia.

### Consumidor idempotente (Inbox)

O RabbitMQ entrega *pelo menos uma vez*, e o Atendimento pode republicar uma mensagem. O `RegistroDeEventos` trata isso numa única transação:

1. **Duplicata:** grava o `MessageId` em `mensagens_processadas`. Se já existia, a mensagem é ignorada.
2. **Ordem:** guarda o último evento de cada consulta pelo `ocorridoEm`. Um evento mais antigo que o último aplicado é descartado.
3. **Efeito:** só então registra a notificação como pendente.

Se algo falhar no meio, nada fica gravado, e o retry reprocessa a mensagem do zero.

### Retry e DLQ

Uma falha no listener gera até 5 tentativas, com espera de 2s que dobra a cada tentativa até 30s. Esgotadas as tentativas, a mensagem vai para a `clinica.eventos.dlx` e fica na `clinica.notificacao.dlq` para inspeção. O `default-requeue-rejected=false` impede o loop infinito de reentrega.

## Rodar

Com o PostgreSQL e o RabbitMQ no ar (o `docker compose` do OdontoPrime sobe os dois):

```bash
DB_USUARIO=postgres DB_SENHA=sua-senha RABBIT_USUARIO=admin RABBIT_SENHA=admin ./mvnw spring-boot:run
```

O banco padrão é `gestao`, criado pelo compose do OdontoPrime (quem subiu o compose antes da versão 1.1.0 precisa rodar `docker compose down -v` uma vez pra ele ser criado). As migrations do Flyway rodam na subida, e as filas e bindings são declarados automaticamente.

## Testes

```bash
./mvnw verify
```

| Teste | O que protege |
|---|---|
| `ModularidadeTest` | A fronteira entre os módulos. Roda sem Docker |
| `RegistroDeEventosTest` | Idempotência, ordem dos eventos e rollback completo em caso de falha |
| `ContratoDosEventosTest` | Que o Gestão lê os eventos exatamente como o Atendimento publica |

Os testes de integração sobem PostgreSQL e RabbitMQ reais com Testcontainers, então precisam do Docker.

## Imagem

O CI roda os testes em cada push e pull request. Em push na `main` ou numa tag `v*`, publica a imagem `ghcr.io/nicholast0rres/odontoprime-gestao`.
