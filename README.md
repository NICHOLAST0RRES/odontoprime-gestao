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
| `relacionamento` | em construção (Fase 4) | Recebe os eventos de consulta do Atendimento, calcula e dispara os lembretes e entrega as notificações pelo Telegram. Vai ganhar a confirmação de presença e o agente de IA |
| `financeiro` | Fase 5 | Orçamentos, cobranças e pagamentos |

```
src/main/java/com/odontoprime/gestao/
├── GestaoApplication.java
├── mensageria/                     # módulo: infraestrutura de mensageria compartilhada
│   └── MensageriaConfig.java
└── relacionamento/                 # módulo: relacionamento com o paciente
    ├── atendimento/                # eventos recebidos do Atendimento (.NET)
    ├── entrada/                    # filas, bindings e listener do RabbitMQ
    ├── processamento/              # Inbox: idempotência, ordem e registro da notificação
    ├── lembretes/                  # política de lembretes, agenda e disparo
    ├── telegram/                   # cliente da Bot API, polling e vinculação do paciente
    └── envio/                      # textos e envio das notificações pendentes
```

No Spring Modulith, o pacote raiz de cada módulo é a sua API pública, e os subpacotes são internos. O `ModularidadeTest` falha se um módulo usar a classe interna de outro, se depender de um módulo que não declarou ou se dois módulos formarem um ciclo.

## Eventos consumidos

Publicados pelo Atendimento no exchange topic `clinica.eventos`, em JSON camelCase.

| Routing key | Record | Disparado por |
|---|---|---|
| `consulta.agendada` | `ConsultaAgendada` | Criação da consulta |
| `consulta.cancelada` | `ConsultaCancelada` | Cancelamento |
| `consulta.reagendada` | `ConsultaReagendada` | Mudança de horário |

Os eventos levam nome e telefone do paciente. É duplicação deliberada: o Gestão funciona sem acessar o banco do Atendimento.

O lembrete não chega por evento. Ele é calculado aqui, a partir da marcação (veja [Lembretes](#lembretes)).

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

## Lembretes

Cada marcação ou remarcação agenda um lembrete na tabela `lembretes`, e o cancelamento o desfaz. A regra fica na `PoliticaDeLembretes`, no fuso da clínica (`gestao.clinica.fuso-horario`):

| Quando a consulta foi marcada | Lembrete |
|---|---|
| Antes das 18h da véspera | `VESPERA`: na véspera, às 18h |
| Depois das 18h da véspera, com mais de 2h de antecedência | `RESERVA`: 2h antes da consulta |
| Com menos de 2h de antecedência | Nenhum |

- **Um lembrete agendado por consulta.** Um índice único parcial (`where status = 'AGENDADO'`) garante isso no banco: remarcar troca o lembrete, não soma outro.
- **O disparo é um comando SQL só.** A cada minuto, o `DisparoDeLembretes` escolhe os vencidos com `for update skip locked`, marca como `ENVIADO` e cria a notificação, numa CTE. Duas instâncias do Gestão não disparam o mesmo lembrete.
- **O relógio é injetado** (`Clock`). Os testes controlam o "agora" e viajam no tempo sem esperar.

## Canal Telegram

As notificações chegam ao paciente por um bot do Telegram. Sem a variável `TELEGRAM_TOKEN`, o canal fica desligado: o Gestão sobe normalmente e as notificações esperam como `PENDENTE`.

### Vinculação

Um bot só manda mensagem pra quem já abriu uma conversa com ele, e cada conversa tem um `chat_id`. O paciente abre o bot e toca em **Compartilhar meu telefone**. O Gestão normaliza o número e grava o par telefone e `chat_id` em `contatos_telegram`.

O telefone é a chave porque é o que os eventos do Atendimento trazem. Os dois lados passam pela classe `Telefones`, que deixa tudo no formato `55` + DDD + número.

| Proteção | Por quê |
|---|---|
| O contato tem que ser do próprio remetente (`contact.user_id == from.id`) | Sem isso, alguém compartilharia o contato de outro paciente e receberia as consultas dele |
| Só conversas privadas | Num grupo, o `chat_id` é do grupo: os avisos do paciente iriam pra todo mundo |
| Só telefones do Brasil | O número do Telegram sempre vem com o código do país. Um número estrangeiro de 11 dígitos seria confundido com um brasileiro |
| O token nunca vai pro log | A URL da Bot API carrega o token, e a mensagem de erro do HTTP repete a URL. Os logs registram só o nome da exceção |

As mensagens chegam por **long polling** (`getUpdates`): o Gestão pergunta ao Telegram, sem precisar de URL pública com HTTPS, que um webhook exigiria. A posição de leitura fica em memória: depois de reiniciar, o Telegram reenvia o que não foi confirmado, e a vinculação é idempotente (upsert pelo telefone).

### Envio

O `EnvioDeNotificacoes` lê as notificações pendentes a cada 10 segundos e dá um status final a cada uma:

| Status | Quando |
|---|---|
| `ENVIADA` | O Telegram aceitou a mensagem |
| `SEM_CANAL` | O paciente não tem Telegram vinculado |
| `EXPIRADA` | A consulta já passou |
| `FALHOU` | O Telegram recusou de vez, ou falhou 5 vezes |

Falha de rede, 5xx e 429 (limite de envio) são temporários: somam uma tentativa e esperam a próxima rodada. Os outros 4xx, como bot bloqueado (403) ou conversa inexistente (400), vão direto pra `FALHOU`, porque repetir não adianta.

O polling e os dois jobs têm uma thread cada (`spring.task.scheduling.pool.size=3`). O polling segura a requisição por até 25s, e com a thread única padrão do Spring travaria o disparo dos lembretes.

## Rodar

Com o PostgreSQL e o RabbitMQ no ar (o `docker compose` do OdontoPrime sobe os dois):

```bash
DB_USUARIO=postgres DB_SENHA=sua-senha RABBIT_USUARIO=admin RABBIT_SENHA=admin ./mvnw spring-boot:run
```

Pra ligar o canal Telegram, acrescente `TELEGRAM_TOKEN=<token do bot>`, criado com o `/newbot` do [@BotFather](https://t.me/BotFather).

> [!WARNING]
> O token vale como senha do bot. Passe por variável de ambiente e nunca coloque no `application.properties`.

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
| `VerificaInboxEgeraLembreteTest` | Que marcar, remarcar e cancelar agendam, trocam e desfazem o lembrete |
| `PoliticaDeLembretesTest` | A regra da véspera às 18h, do lembrete reserva e do corte de 2h |
| `DisparoDeLembretesTest` | Que só os lembretes vencidos viram notificação, uma vez só |
| `TelefonesTest` | Que o telefone da clínica e o do Telegram chegam ao mesmo formato |
| `ClienteTelegramTest` | O contrato com a Bot API, contra um servidor HTTP falso |
| `VinculoDoTelegramTest` | Quem pode vincular qual telefone: só o próprio contato, só em conversa privada |
| `TextosDasNotificacoesTest` | O texto de cada notificação, no fuso da clínica |
| `EnvioDeNotificacoesTest` | O status final de cada notificação e o caminho completo do lembrete até o Telegram |

Os testes de integração sobem PostgreSQL e RabbitMQ reais com Testcontainers, então precisam do Docker. Nenhum teste fala com o Telegram de verdade: o `ClienteTelegram` é simulado, e o canal fica desligado.

## Imagem

O CI roda os testes em cada push e pull request. Em push na `main` ou numa tag `v*`, publica a imagem `ghcr.io/nicholast0rres/odontoprime-gestao`.
