# CoopPay

[![CI](https://github.com/IsmaelBPS/CoopPay/actions/workflows/ci.yml/badge.svg)](https://github.com/IsmaelBPS/CoopPay/actions/workflows/ci.yml)

Núcleo de movimentações financeiras entre associados de uma cooperativa de crédito, projetado com foco em **consistência de saldo sob concorrência**, **rastreabilidade** e **comunicação assíncrona** entre serviços.

---

## Arquitetura & Decisões Técnicas

O projeto segue uma organização modular por contexto de domínio, separando camadas de entrada (`api`), regras de negócio (`domain` / service) e persistência (`infrastructure`):

```text
src/main/java/com/ismael/CoopPay/
├── associate/
│   ├── api/                        # Controllers e DTOs com Bean Validation
│   ├── domain/                     # Entidades de domínio e portas (AssociateRepository)
│   ├── infrastructure/persistence/ # Entidade JPA e adaptador de repositório
│   └── AssociateService.java       # Regras de negócio de associados
├── shared/
│   ├── api/                        # Tratamento global de erros (GlobalExceptionHandler / ProblemDetail)
│   └── exception/                  # Exceções de domínio reutilizáveis
└── account/                        # Módulo de contas e movimentações (em evolução)
```

- **Ports & Adapters (Hexagonal leve):** o domínio define interfaces de repositório (ex: `AssociateRepository`), mantendo as regras de negócio desacopladas de detalhes do JPA.
- **Integridade de schema com Flyway + `ddl-auto=validate`:** o Hibernate apenas valida o schema em runtime; toda evolução de tabelas passa por migrações SQL versionadas (`src/main/resources/db/migration`).
- **Testes realistas com Testcontainers:** testes de integração sobem instâncias reais de PostgreSQL e Kafka via Docker, evitando divergências comuns de bancos em memória.
- **Testes de mutação com PITest:** além de cobertura tradicional, o projeto utiliza mutation testing para validar a real eficácia dos testes unitários.

---

## Tecnologias

### Em uso na aplicação
- **Core & API:** Java 21, Maven (`mvnw`), Spring Boot 4.2.0, Spring Web MVC, Bean Validation, Springdoc OpenAPI (Swagger UI), Lombok, Spring Boot DevTools
- **Persistência:** PostgreSQL 16 (`postgres:16-alpine`), Spring Data JPA / Hibernate, Flyway (`flyway-database-postgresql`)
- **Observabilidade:** Spring Boot Actuator (`/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/prometheus`), Micrometer + Prometheus, Micrometer Tracing + OpenTelemetry (exportação OTLP para Grafana Tempo e `traceId`/`spanId` no MDC/logs), métricas customizadas de negócio, observabilidade Kafka habilitada e perfil `prod` com logs estruturados ECS (`application-prod.properties`)
- **Infraestrutura & Testes:** Docker Compose (PostgreSQL, Kafka, Prometheus, Tempo, Grafana), JUnit 5, Spring Boot Test, Testcontainers (PostgreSQL e Kafka), PITest (`pitest-maven`)

### Provisionadas para as próximas etapas
- **Apache Kafka 3.9.0** (`apache/kafka` em modo KRaft) + **Spring for Apache Kafka** e **Kafka UI** — infraestrutura e `TestcontainersConfiguration` já configurados; producers/consumers ainda serão implementados nos fluxos de transação.


### Frontend
- O proxy do vite deve ser usado somente em desenvolvimento, implementar um proxy reverso em produção.

---

## Como executar localmente

### Pré-requisitos
- Java 21+
- Docker e Docker Compose

### 1. Configurar variáveis de ambiente
```bash
cp .env.example .env
```

### 2. Subir infraestrutura (PostgreSQL e Kafka)
```bash
docker compose up -d
```

*(Opcional)* Para subir a stack de observabilidade (**Prometheus**, **Grafana Tempo** e **Grafana**):
```bash
docker compose --profile observability up -d
```

*(Opcional)* Para subir todas as ferramentas (**Kafka UI** na porta `8080` + observabilidade):
```bash
docker compose --profile tools up -d
```

### 3. Iniciar a aplicação
```bash
./mvnw spring-boot:run
```

*(Opcional)* Para rodar com o perfil de produção (logs JSON ECS, `sampling=0.1` e Actuator restrito):
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod
```

A API sobe por padrão na porta **`3499`** com prefixo **`/api/v1`**.

Portas da observabilidade local:
- **Grafana:** `http://localhost:3000` (dashboard provisionado `CoopPay - Observability Overview`)
- **Prometheus:** `http://localhost:9090`
- **Tempo:** `http://localhost:3200` (OTLP HTTP `4318` / gRPC `4317`)
- **Actuator Prometheus:** `http://localhost:3499/actuator/prometheus`

---

## Endpoints disponíveis

Documentação interativa da API:
- **Swagger UI:** `http://localhost:3499/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:3499/v3/api-docs`

### Associados (`/api/v1/associates`)
| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `POST` | `/api/v1/associates` | Cadastra um novo associado (`409` se o e-mail já existir) |
| `GET` | `/api/v1/associates/{id}` | Busca associado por UUID |
| `PUT` | `/api/v1/associates/{id}` | Atualiza dados do associado |
| `DELETE` | `/api/v1/associates/{id}` | Remove associado |

Exemplo de cadastro (`POST /api/v1/associates`):
```sh
curl -X POST http://localhost:3499/api/v1/associates \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Maria Silva",
    "email": "maria@cooppay.com",
    "password": "senha-segura",
    "type": "INDIVIDUAL"
  }'
```
*(Valores válidos para `type`: `INDIVIDUAL` ou `COMPANY`.)*

### Contas (`/api/v1/accounts`)
| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `POST` | `/api/v1/accounts` | Abre conta para um associado (`409` se já possuir conta) |
| `GET` | `/api/v1/accounts/{id}` | Busca conta por UUID |
| `GET` | `/api/v1/accounts/{id}/balance` | Consulta o saldo da conta |
| `POST` | `/api/v1/accounts/{id}/deposit` | Depósito (exige `Idempotency-Key`) |
| `POST` | `/api/v1/accounts/{id}/withdraw` | Saque (exige `Idempotency-Key`) |
| `POST` | `/api/v1/accounts/{id}/transfers` | Transferência para outra conta (exige `Idempotency-Key`) |

As operações de depósito, saque e transferência exigem o header `Idempotency-Key` (máx. 100 caracteres; `400` quando ausente). Retries com a mesma chave devolvem o resultado original (`balance` é o saldo logo após a operação, com `transactionId` e `amount`); rejeições de negócio (`422` saldo insuficiente, `409` conta inativa) também são repetidas com a mesma chave; a mesma chave com dados ou operação diferentes retorna `409`. Valores monetários aceitam no máximo 2 casas decimais e devem ser maiores que zero.

Exemplos:
```sh
# Abrir conta
curl -X POST http://localhost:3499/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{"associateId": "<uuid-do-associado>"}'

# Depósito
curl -X POST http://localhost:3499/api/v1/accounts/<account-id>/deposit \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: dep-0001" \
  -d '{"amount": 150.50}'

# Transferência
curl -X POST http://localhost:3499/api/v1/accounts/<account-id>/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: trf-0001" \
  -d '{"targetAccountId": "<uuid-da-conta-destino>", "amount": 50.00}'
```

### Ledger (`/api/v1/ledger`)
Livro-razão imutável, somente leitura.

| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `GET` | `/api/v1/ledger/{id}` | Busca um lançamento por UUID |
| `GET` | `/api/v1/ledger/accounts/{accountId}` | Extrato (lançamentos) de uma conta |
| `GET` | `/api/v1/ledger/transactions/{transactionId}` | Lançamentos de uma transação (ex.: débito e crédito de uma transferência) |

### Operacional
| Rota | Descrição |
| :--- | :--- |
| `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/prometheus` | Health check e métricas |

> Autenticação: `POST /api/v1/auth/login` (`{email, password}`) devolve um JWT RS256 de 15 min (claims `sub`, `role`, `iss`, `iat`, `exp` e `associateId` para associados). Envie `Authorization: Bearer <token>`. Actuator e Swagger seguem abertos; todo o resto exige token. Gere o par de chaves RSA conforme o `.env.example` (sem chaves, fora do perfil `prod`, é gerado um par efêmero).
>
> | Perfil | Pode |
> | :--- | :--- |
> | `ADMIN` | tudo: cadastrar/editar/remover associados, abrir contas, ver qualquer conta e extrato |
> | `ASSOCIATE` | ver o próprio cadastro; ver, depositar, sacar e transferir (como origem) só na própria conta; extrato da própria conta |

---

## Testes

Executar testes unitários e de integração (requer Docker ativo para o Testcontainers):
```bash
./mvnw test
```

Executar testes de mutação com PITest:
```bash
./mvnw test-compile org.pitest:pitest-maven:mutationCoverage
```

A pipeline de CI (`.github/workflows/ci.yml`) roda a cada push na `main` e em pull requests: testes do backend com Testcontainers, build do frontend e validação do `docker-compose.yml`.

---

## Roadmap
- [x] Implementação completa do módulo de contas (`account`):
  - [x] Migration Flyway criando a tabela `accounts` (vínculo com `associates`, saldo `NUMERIC(19, 2)`, status e timestamps)
  - [x] Camada de persistência (`account/infrastructure/persistence/`: `AccountEntity`, `AccountJPARepository` e `AccountRepositoryAdapter`)
  - [x] Regras de negócio no `AccountService` integradas ao `LedgerService` (abertura de conta, consulta de saldo, depósito, saque e transferência entre associados)
  - [x] Endpoints REST e DTOs validados em `account/api/` (`AccountController`, requests/responses e limpeza do stub `balanceRequest`)
  - [x] Testes unitários e de integração (Testcontainers) para o módulo `account` e conexão do frontend (`AccountsPage.tsx`) com a API real
- [x] Controle de concorrência de saldo e consistência transacional com **lock pessimista** (`@Lock(LockModeType.PESSIMISTIC_WRITE)` / `SELECT ... FOR UPDATE` no PostgreSQL):
  - [x] Bloqueio exclusivo da linha da conta nas operações de depósito, saque e transferência para evitar *race conditions* e débitos simultâneos sobre saldo desatualizado
  - [x] Prevenção de *deadlock* em transferências entre duas contas adquirindo os locks em ordem determinística (ordenação por `accountId`)
  - [x] Mapeamento de exceções de domínio financeiro (ex.: saldo insuficiente, conta inexistente/bloqueada e transferência para a mesma conta) no `GlobalExceptionHandler` (`ProblemDetail`)
  - [x] Testes de integração concorrentes com múltiplas threads e PostgreSQL real (Testcontainers) validando ausência de saldo negativo e de *deadlocks*
- [x] Ledger imutável de movimentações para auditoria e rastreabilidade (`@Immutable` na entidade, trigger no PostgreSQL bloqueando `UPDATE`/`DELETE` e FK `ledger_entries.account_id` → `accounts`)
- [ ] Idempotência obrigatória nas movimentações (PRD: retry não pode duplicar débito/crédito):
  - [x] Header `Idempotency-Key` obrigatório em depósito, saque e transferência (400 quando ausente), removendo a geração aleatória de chave em `AccountService.keyOrRandom`
  - [x] Persistir o destino da transferência no ledger (migration `V6`, sem alterar a `V2`) e comparar o payload completo no replay, retornando 409 em divergência
  - [x] Replay devolve o resultado original da operação, e não o saldo atual da conta (`balance` = `balance_after` do lançamento, mais `transactionId` e `amount` na resposta)
  - [x] Chave de idempotência única por conta (migration `V9`): reutilizá-la em outra operação (ex.: depósito e depois saque) retorna 409
  - [ ] Escopo da chave definido junto com a autenticação (por associado autenticado, e não só por conta)
  - [x] Tabela `idempotency_keys` (migration `V10`, hash do request + rejeição armazenada) cobrindo operações rejeitadas por regra de negócio (saldo insuficiente, conta inativa): o retry com a mesma chave devolve a mesma rejeição e não reavalia o saldo atual; a transação confirma a rejeição via `noRollbackFor`. Sucessos continuam sendo reproduzidos a partir do ledger
  - [x] Testes: retry sem header, retry com destino diferente, retry idêntico sem novo débito e requisições paralelas com a mesma chave gerando um único débito, replay após outra movimentação, chave reutilizada em outra operação e replay de rejeições
- [ ] Mensageria Assíncrona (Apache Kafka):
  - [ ] Definição de tópicos e contratos de eventos financeiros (ex.: depósito, saque e transferência confirmados)
  - [ ] Publicação confiável pós-commit (`@TransactionalEventListener(AFTER_COMMIT)` ou padrão Transactional Outbox) evitando eventos de transações que sofreram rollback
  - [ ] Implementação de producers e consumers (`KafkaTemplate` / `@KafkaListener`) com tratamento de falhas/DLQ e idempotência no consumo
  - [ ] Testes de integração com Kafka real via Testcontainers validando publicação, consumo e propagação de `traceId`
- [ ] Autenticação, Autorização e Hardening:
  - [x] Inclusão do `spring-boot-starter-security` com autenticação (login + JWT RS256) e proteção das rotas da API
  - [x] Validação de posse/autorização garantindo que o associado autenticado acesse/movimente apenas suas próprias contas e extratos
  - [ ] Configuração explícita de CORS / proxy reverso para o frontend em produção
  - [ ] Hardening de produção no `docker-compose.yml` (remover acesso anônimo de admin do Grafana e restringir exposições locais)
- [ ] Conexão do Frontend com o Backend:
  - [x] Substituir dados mockados de `AccountsPage.tsx` (`PREVIEW_ACCOUNTS`) e habilitar criação de conta, consulta de saldo, depósito, saque e transferência via API
  - [x] Conectar `LedgerPage.tsx` aos endpoints reais de `LedgerController` (`/api/v1/ledger/accounts/{accountId}` e `/transactions/{transactionId}`) removendo `PREVIEW_LEDGER`
  - [ ] Conectar `LoginPage.tsx` (`auth/api.ts`) ao endpoint real `/api/v1/auth/login` com JWT, removendo a dependência da sessão local (`preview`)
- [ ] Separação entre Portal do Associado e Central Administrativa:
  - [ ] Diferenciação de perfis/roles (`ASSOCIATE` vs `ADMIN`) no backend e proteção das rotas administrativas (CRUD de associados, abertura de contas de terceiros e consulta global de ledger)
  - [ ] Endpoints escopados ao associado autenticado (ex.: listar minhas contas, consultar meu saldo e meu extrato sem informar `associateId`/`accountId` manualmente)
  - [ ] Visão dedicada de autoatendimento no frontend para o associado (seleção automática das próprias contas, saldo, transferências e extrato), separada do painel administrativo da cooperativa
- [ ] Testes, Observabilidade de Contas e Ajustes Pontuais:
  - [ ] Logs estruturados e métricas de negócio (`MeterRegistry`) no `AccountService` e fluxos de concorrência/locking (operações, saldo insuficiente e conflitos)
  - [ ] Suíte de testes unitários e de integração (Testcontainers) cobrindo `account/` e mensageria Kafka
  - [ ] Endpoints de listagem/paginação (`GET /api/v1/associates` e paginação no `LedgerController` em `/accounts/{accountId}`)
  - [x] Alinhar `<java.version>` no `pom.xml` (17 → 21) com `AGENTS.md` e `.github/workflows/ci.yml`
- [x] Configuração explícita de observabilidade básica e health checks via Spring Boot Actuator (`traceId`/`spanId` com OpenTelemetry e logs de negócio)
- [x] Métricas Prometheus (`/actuator/prometheus`) e métricas customizadas de negócio (`cooppay.ledger.entries.*`, `cooppay.associates.operations`)
- [x] Propagação de `traceId` preparada no Apache Kafka (`spring.kafka.template.observation-enabled=true` e `spring.kafka.listener.observation-enabled=true`)
- [x] Stack local de observabilidade no Docker Compose (Prometheus, Grafana Tempo e Grafana com datasources/dashboard provisionados) e exportação OTLP
- [x] Perfil de produção (`application-prod.properties` com logs estruturados ECS, restrição de `show-details` no Actuator e `sampling.probability=0.1`)
- [x] Pipeline de CI no GitHub Actions (backend `./mvnw test` com Testcontainers, build do frontend e validação do `docker-compose.yml`)
- [x] Segurança de senha dos associados (hashing seguro com BCrypt/Argon2 antes de persistir)
- [x] Mitigação de race conditions na idempotência (tratamento de violação de chave única para requisições concorrentes com mesma `idempotencyKey`)
- [x] Tratamento global de erros na API REST (`@RestControllerAdvice` / `ProblemDetail` para padronizar respostas 4xx/5xx e mapear exceções de domínio e validação)
- [ ] Integração com serviços AWS em ambiente local usando Floci no Docker Compose (ex.: S3 para comprovantes, SQS/SNS e SES)
- [ ] Criar um domínio de repositório global e em seguida extender para os domínios de cada serviço.