# TEST_COVERAGE.md — Cobertura de Testes: chatZ

> Relatório histórico de cobertura da implementação Node removida. Os comandos e estimativas abaixo não se aplicam ao backend Java atual.

> **Data:** 2026-11-19  
> **Versão:** 0.1.0  
> **Auditor:** Engenheiro de QA (IA)

---

## ⚠️ Limitação Crítica: Cobertura Real Não Mensurável

> [!IMPORTANT]
> A cobertura de código **não pode ser medida** no ambiente atual porque os testes requerem uma conexão PostgreSQL com banco de dados `chatz_test`, que não está disponível neste ambiente de desenvolvimento/análise.
>
> O ambiente local usa SQLite (`file:./dev.db`) via `DATABASE_URL`, mas o test runner exige `TEST_DATABASE_URL` apontando para PostgreSQL.
>
> **Consequência:** Os números de cobertura abaixo são **estimativas baseadas em análise manual** do que os test cases exercitam versus as funcionalidades implementadas. Não são métricas reais de cobertura de linhas/branches.

Para obter cobertura real, consulte a seção [Comandos de Execução com Cobertura](#comandos-de-execução-com-cobertura).

---

## 1. Status Atual da Cobertura

### Resumo por Módulo (Estimativa Manual)

| Módulo | Funcionalidades | Testadas | Estimativa | Prioridade |
|---|---|---|---|---|
| Auth — Login | 3 | 2 | ~65% | 🔴 Alta |
| Auth — Perfil (`/me`) | 6 | 5 | ~80% | 🔴 Alta |
| Auth — Usuários (admin) | 5 | 1 | ~20% | 🔴 Alta |
| Tickets — CRUD | 8 | 5 | ~60% | 🔴 Alta |
| Tickets — Assign (race cond.) | 3 | 2 | ~65% | 🔴 Alta |
| Tickets — Participantes | 4 | 3 | ~70% | 🟡 Média |
| Tickets — Tags | 2 | 0 | 0% | 🟡 Média |
| Tickets — Notas | 2 | 0 | 0% | 🟡 Média |
| Mensagens — Envio/Listagem | 4 | 2 | ~45% | 🔴 Alta |
| Mensagens — Read receipts | 4 | 4 | ~90% | 🟢 OK |
| Mensagens — Figurinha (path traversal) | 2 | 0 | 0% | 🔴 Alta |
| Contatos — CRUD | 5 | 3 | ~55% | 🟡 Média |
| Setores — CRUD | 4 | 0 | 0% | 🟡 Média |
| Transferências | 3 | 1 | ~30% | 🟡 Média |
| WhatsApp — Webhook | 5 | 1 | ~20% | 🔴 Alta |
| Bot — Fluxo conversacional | 4 | 0 | 0% | 🟡 Média |
| Uploads — POST /uploads | 3 | 0 | 0% | 🟡 Média |
| Performance — Métricas | 5 | 4 | ~75% | 🟢 OK |
| Follow-ups | 4 | 0 | 0% | 🟢 Baixa |
| Quick Replies | 3 | 0 | 0% | 🟢 Baixa |
| Stickers | 3 | 0 | 0% | 🟢 Baixa |
| CORS | 2 | 2 | 100% | 🟢 OK |
| Middleware Auth (JWT) | 4 | 2 | ~50% | 🔴 Alta |
| **TOTAL ESTIMADO** | **93** | **37** | **~40%** | — |

---

## 2. Inventário Completo de Testes Existentes

### Arquivo: `backend/test/routes.test.cjs`

**Framework:** Node.js built-in `node:test`  
**Tipo:** Integração + API (HTTP real, banco PostgreSQL isolado)  
**Tamanho:** 101.173 bytes (~2967 linhas, 38 blocos `test()`)

#### Bloco de Setup (`before` / `after`)
- Reset do banco (`prisma migrate reset --force`)
- Criação de fixtures: sector, adminUser, agentUser, clientUser, inactiveUser, ticket, messages, activeParticipant, inactiveParticipant

#### Testes Existentes

| # | ID | Descrição | Módulo | Tipo |
|---|---|---|---|---|
| 1 | SMOKE-01 | Todas as rotas respondem com status correto (401/400/200/404) | Global | Smoke |
| 2 | CORS-01 | Origins permitidos (Vercel) são aceitos | CORS | Integração |
| 3 | CORS-02 | Origins não-permitidos são rejeitados | CORS | Integração |
| 4 | PERF-01 | Métricas: sessão agent iniciada ao assumir ticket | Performance | Integração |
| 5 | PERF-02 | Métricas: sessão encerrada ao fechar ticket | Performance | Integração |
| 6 | PERF-03 | Métricas: sessão atualizada ao transferir ticket | Performance | Integração |
| 7 | PERF-04 | Rating via WhatsApp: bot captura avaliação | Performance | Integração |
| 8 | PERF-05 | Ticket fechado não é reaberto por nova mensagem | Performance | Integração |
| 9 | A01 | Login com credenciais válidas retorna 200 + token | Auth | API |
| 10 | A02 | Login com senha inválida retorna 401 | Auth | API |
| 11 | A03 | Login reativa agente OFFLINE → ONLINE | Auth | API |
| 12 | A05 | Perfil: GET /auth/me retorna dados do usuário | Auth | API |
| 13 | A07 | Perfil: PATCH /auth/me atualiza name/email | Auth | API |
| 14 | A08 | Perfil: PATCH /auth/me bloqueia escalada de role | Auth | API |
| 15 | A09 | Perfil: PATCH /auth/me bloqueia email duplicado | Auth | API |
| 16 | A10 | Perfil: PATCH /auth/me bloqueia telefone duplicado | Auth | API |
| 17 | A11 | Troca de senha: válida com senha atual correta | Auth | API |
| 18 | A12 | Troca de senha: rejeita senha atual incorreta | Auth | API |
| 19 | A13 | Preferências: som e notificação atualizados | Auth | API |
| 20 | A14 | Status de agente: só o próprio pode mudar | Auth | API |
| 21 | A15 | Status de agente: admin bloqueado na rota de agente | Auth | API |
| 22 | MSG-01 | Read receipts: staff marca como lido | Mensagens | API |
| 23 | MSG-02 | Read receipts: cliente marca como lido (separado) | Mensagens | API |
| 24 | MSG-03 | Read receipts: não-autorizado é bloqueado | Mensagens | API |
| 25 | MSG-04 | Read receipts: GET não marca como lido | Mensagens | API |
| 26 | CON-01 | Contato enriquecido: email, conversas, última interação | Contatos | Integração |
| 27 | CON-02 | Contato: listagem retorna dados corretos | Contatos | Integração |
| 28 | CON-03 | Contato: criação a partir de ticket | Contatos | Integração |
| 29 | TKT-01 | Visibilidade: agentes veem WAITING/IN_PROGRESS | Tickets | API |
| 30 | TKT-02 | Visibilidade: admins veem todos os status | Tickets | API |
| 31 | TKT-03 | Histórico: agente vê apenas os próprios | Tickets | API |
| 32 | TKT-04 | Histórico: admin filtra por agente | Tickets | API |
| 33 | TKT-05 | Assumir: ticket sem setor é rejeitado | Tickets | Integração |
| 34 | TKT-06 | Assumir: ticket com setor correto é aceito | Tickets | Integração |
| 35 | TKT-07 | Assumir: race condition — segundo agent é bloqueado | Tickets | Integração |
| 36 | TKT-08 | Assumir: ticket direcionado para agente específico | Tickets | Integração |
| 37 | PART-01 | Participante: adicionar usuário inativo retorna 400 | Tickets | API |
| 38 | PART-02 | Participante: adicionar usuário já participando retorna 409 | Tickets | API |

---

### Arquivos de Teste Criados na Etapa 3

> [!NOTE]
> Os arquivos abaixo foram adicionados durante a Etapa 3 de implementação (2026-11-19). Veja `QA_AUDIT.md` §Etapa 3 para detalhes.

#### `backend/test/messages-transfers.test.cjs` (a criar)
Testes standalone para:
- Mensagens: envio, edição, listagem
- Transferências de tickets (para usuário e setor)
- Follow-ups

#### `backend/test/webhook-uploads.test.cjs` (a criar)
Testes standalone para:
- WhatsApp webhook (W04, W05, W06, W07)
- Uploads de arquivo (U01, U02, U03)
- Path traversal em `readStickerFile` (unitário)

---

## 3. Lacunas de Cobertura — Funcionalidades sem Teste

### 🔴 Alta Prioridade (risco crítico sem cobertura)

| Funcionalidade | Rota | Risco |
|---|---|---|
| Login com usuário inativo | `POST /auth/login` | Acesso indevido |
| Login com cliente (sem senha) | `POST /auth/login` | Comportamento indefinido |
| Token malformado / sem token | `*` | Acesso não-autorizado |
| Usuário inativo com token válido | `*` | Acesso após desativação |
| CRUD de usuários admin (PATCH, DELETE) | `/auth/users/:id` | Escalada de privilégios |
| WhatsApp webhook: novo contato cria fluxo | `POST /whatsapp/webhook` | Regressão bot |
| WhatsApp webhook: payload malformado | `POST /whatsapp/webhook` | Crashe do servidor |
| Path traversal em `readStickerFile` | (unitário) | Vazamento de arquivos |
| Upload: arquivo sem extensão/tipo | `POST /uploads` | Armazenamento indevido |

### 🟡 Média Prioridade

| Funcionalidade | Rota |
|---|---|
| CRUD completo de Setores | `/sectors` |
| Notas internas de ticket | `/tickets/:id/notes` |
| Tags em tickets | `/tickets/:id/tags` |
| Transferência de ticket | `/tickets/:id/transfer` |
| Bot: simulação de conversa | `POST /bot/simulate` |
| Follow-ups: CRUD | `/follow-ups` |
| Quick Replies: CRUD | `/quick-replies` |
| Stickers: CRUD | `/stickers` |

### 🟢 Baixa Prioridade

| Funcionalidade | Rota |
|---|---|
| Performance: métricas diárias | `GET /performance/mine/daily` |
| Performance: resumo | `GET /performance/mine/summary` |
| Performance: atividade recente | `GET /performance/mine/recent` |

---

## 4. Comandos para Executar com Cobertura

> [!IMPORTANT]
> Estes comandos requerem PostgreSQL configurado e a variável `TEST_DATABASE_URL` definida.

### Pré-requisitos
```bash
# 1. Subir o banco de dados (se usando Docker)
npm run db:up

# 2. Configurar variável de ambiente no .env
# TEST_DATABASE_URL=postgresql://postgres:postgres@localhost:5432/chatz_test
```

### Executar suite principal com cobertura
```bash
# Cobertura com Node.js built-in (--experimental-coverage)
npm run test:coverage

# Equivalente direto:
npm run build && node --experimental-coverage --test test/routes.test.cjs
```

### Executar todos os arquivos de teste
```bash
npm run test:all

# Equivalente direto:
npm run build && node --test test/routes.test.cjs test/messages-transfers.test.cjs test/webhook-uploads.test.cjs
```

### Cobertura completa (todos os arquivos)
```bash
npm run build && node --experimental-coverage --test test/routes.test.cjs test/messages-transfers.test.cjs test/webhook-uploads.test.cjs
```

> [!TIP]
> O flag `--experimental-coverage` do Node.js gera um relatório de cobertura no diretório `coverage/` em formato LCOV. Para visualização HTML, use `genhtml` (do pacote `lcov`) ou ferramentas como VS Code Coverage Gutters.

### Visualizar relatório de cobertura
```bash
# Instalar lcov (Linux/Mac)
# apt-get install lcov   ou   brew install lcov

# Gerar HTML a partir do LCOV
genhtml coverage/lcov.info --output-directory coverage/html

# Abrir no browser
open coverage/html/index.html
```

---

## 5. Metas de Cobertura por Módulo

| Módulo | Meta Mínima | Meta Ideal | Prazo Sugerido |
|---|---|---|---|
| Auth — Login + JWT | 90% | 95% | Etapa 3 |
| Auth — Usuários (admin) | 80% | 90% | Etapa 3 |
| Auth — Perfil (`/me`) | 85% | 95% | Etapa 3 |
| Tickets — CRUD + Status | 80% | 90% | Etapa 3 |
| Tickets — Assign (race cond.) | 90% | 95% | Etapa 3 |
| Tickets — Participantes | 80% | 90% | Etapa 3 |
| Mensagens — Envio/Leitura | 75% | 85% | Etapa 3 |
| Contatos — CRUD | 70% | 80% | Etapa 4 |
| Setores — CRUD | 80% | 90% | Etapa 3 |
| Transferências | 75% | 85% | Etapa 3 |
| WhatsApp — Webhook | 70% | 80% | Etapa 3 |
| Bot — Fluxo | 60% | 75% | Etapa 4 |
| Uploads | 70% | 80% | Etapa 3 |
| Performance | 75% | 85% | Etapa 4 |
| Middleware Auth (JWT) | 90% | 95% | Etapa 3 |
| **Global** | **70%** | **80%** | **Etapa 4** |

> [!NOTE]
> Metas definidas com base na criticidade e risco de cada módulo. Módulos com lógica de segurança (Auth, JWT, Tickets) têm metas mais altas.

---

## 6. Histórico

| Data | Versão | Descrição |
|---|---|---|
| 2026-11-19 | 1.0.0 | Documento inicial — análise manual, sem execução real |
