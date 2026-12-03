# QA_AUDIT.md — Auditoria de Qualidade: chatZ

> Auditoria histórica da implementação Node removida. A arquitetura e os resultados descritos abaixo não representam o backend Java atual.

> **Data:** 2026-11-19  
> **Auditor:** Engenheiro de QA Sênior (IA)  
> **Etapa:** 1 — Diagnóstico Inicial

---

## 1. VISÃO GERAL DA ARQUITETURA

### Stack Tecnológica

| Camada | Tecnologias |
|---|---|
| **Backend** | Node.js + TypeScript, Express 5, Prisma ORM 6, Socket.IO 4, Zod, JWT, bcryptjs |
| **Banco de dados** | PostgreSQL (produção) · SQLite (dev, via `DATABASE_URL=file:./dev.db`) |
| **Frontend** | React 19, Vite 8, Zustand, Axios, Socket.IO-client, React Router 7, TailwindCSS |
| **Integração externa** | Evolution API (WhatsApp), API Meta (Instagram — não identificada no código) |
| **Infraestrutura** | Docker Compose (PostgreSQL), Render (deploy), Vercel (frontend) |
| **Testes existentes** | Node.js built-in test runner (`node:test`), banco de testes PostgreSQL isolado |

### Arquitetura Backend

```
backend/src/
├── app.ts                        # Express app + middlewares + rotas
├── server.ts                     # HTTP + Socket.IO init
├── config/
│   ├── env.ts                    # Zod-validated env vars
│   └── prisma.ts                 # Prisma client singleton
├── middlewares/
│   ├── auth.ts                   # JWT auth + requireRole
│   └── errorHandler.ts           # AppError centralizado
├── sockets/
│   └── socket.server.ts          # Socket.IO server + room management
├── utils/
│   ├── jwt.ts                    # signToken / verifyToken
│   └── routeParams.ts            # Utilitário de params
└── modules/
    ├── auth/                     # Login, perfil, usuários (CRUD admin)
    ├── tickets/                  # Tickets, notas, participantes, tags, permissões
    ├── messages/                 # Envio, listagem, leitura de mensagens
    ├── contacts/                 # CRUD contatos + identidade
    ├── sectors/                  # CRUD setores
    ├── transfers/                # Transferência de tickets
    ├── whatsapp/                 # Webhook + perfil WhatsApp
    ├── bot/                      # Fluxo de bot conversacional
    ├── uploads/                  # Upload de arquivos (Multer)
    ├── quickReplies/             # Respostas prontas
    ├── stickers/                 # Figurinhas dos atendentes
    ├── followUps/                # Follow-ups agendados
    ├── performance/              # Métricas de desempenho + avaliações
    └── tags/                     # Listagem de tags
```

---

## 2. MODELOS DE DADOS (Prisma)

| Modelo | Descrição | Relações-chave |
|---|---|---|
| `User` | Agentes, admins e clientes | Sector, Tickets, Messages, Stickers, FollowUps, Sessions, Ratings |
| `Sector` | Setores de atendimento | Users, Tickets, Conversations |
| `Ticket` | Atendimento principal | Client, Agent, Sector, Messages, Transfers, Participants, Notes, Tags, Sessions, Rating |
| `Message` | Mensagens do ticket | Ticket, Sender (User) |
| `Conversation` | Estado do bot por telefone | Ticket, Sector |
| `Transfer` | Histórico de transferências | Ticket, FromUser, ToUser, ToSector |
| `TicketParticipant` | Participantes adicionados | Ticket, User, AddedBy |
| `TicketNote` | Notas internas | Ticket, Author |
| `FollowUp` | Agenda de follow-ups | Ticket, Creator |
| `AgentTicketSession` | Sessões de atendimento (métricas) | Ticket, Agent |
| `TicketRating` | Avaliações de atendimento | Ticket, Agent |
| `Tag` | Etiquetas para tickets e contatos | Tickets, Contacts |
| `Contact` | Contatos externos (normalizado) | Tags |
| `QuickReply` | Respostas prontas | — |
| `Sticker` | Figurinhas dos atendentes | User |

---

## 3. INVENTÁRIO DE FUNCIONALIDADES

### Auth & Usuários
- [x] Login com email/senha (JWT)
- [x] Perfil do usuário logado (`GET /auth/me`)
- [x] Atualização de perfil (`PATCH /auth/me`) — sanitização de campos, bloqueio de escalada de privilégio
- [x] Troca de senha com verificação atual (`PUT /auth/me/password`)
- [x] Atualização de status do agente (`PUT /auth/me/status`)
- [x] Preferências de notificação (`PATCH /auth/me/preferences`)
- [x] Upload/remoção de foto de perfil (`POST/DELETE /auth/me/profile-picture`)
- [x] CRUD de usuários (admin) — `POST/GET/PATCH/DELETE /auth/users/:id`
- [x] Soft delete de usuários
- [x] Status OFFLINE → ONLINE automático no login de agentes

### Tickets
- [x] Criar ticket (cliente) — `POST /tickets`
- [x] Listar tickets (filtros por papel, status, prioridade, setor, mine)
- [x] Histórico de tickets resolvidos/fechados com busca textual
- [x] Buscar ticket por ID com controle de acesso
- [x] Assumir ticket com prevenção de race condition (`updateMany` atômico)
- [x] Atualizar status (WAITING → IN_PROGRESS → RESOLVED/CLOSED)
- [x] Atualizar prioridade
- [x] Adicionar/remover participantes
- [x] Listar participantes
- [x] Adicionar/remover tags
- [x] Notas internas (CRUD)
- [x] Histórico de transferências

### Mensagens
- [x] Listar mensagens do ticket
- [x] Enviar mensagem (texto, arquivo, áudio, figurinha)
- [x] Integração de envio para WhatsApp via Evolution API
- [x] Marcar mensagens como lidas (staff/cliente separadamente)
- [x] Eventos em tempo real via Socket.IO

### Contatos
- [x] Listar contatos com enriquecimento (email, histórico, última interação)
- [x] Criar/atualizar/deletar contato
- [x] Criar contato a partir de ticket
- [x] Buscar contato por ticket
- [x] Adicionar/remover tags no contato
- [x] Iniciar conversa WhatsApp a partir de contato

### Setores
- [x] CRUD completo de setores

### Transferências
- [x] Transferir ticket para usuário ou setor
- [x] Encerramento de sessão do agente atual + início do novo

### WhatsApp / Bot
- [x] Webhook de entrada (`POST /whatsapp/webhook`) — processamento de eventos Evolution API
- [x] Fluxo de bot conversacional (seleção de setor, fila de agente)
- [x] Encaminhamento automático de mensagens
- [x] Envio de mensagens de texto, mídia e figurinha via WhatsApp

### Uploads
- [x] Upload de arquivos via Multer (`POST /uploads`)
- [x] Arquivos servidos estaticamente (`/uploads/*`)

### Performance / Métricas
- [x] Métricas agregadas do agente (`GET /performance/mine`)
- [x] Resumo de desempenho (`GET /performance/mine/summary`)
- [x] Métricas diárias (`GET /performance/mine/daily`)
- [x] Atividade recente (`GET /performance/mine/recent`)
- [x] Captura de avaliação por WhatsApp
- [x] Sessões de atendimento (AgentTicketSession)

### Follow-ups
- [x] CRUD de follow-ups (`POST/PATCH /follow-ups`)
- [x] Completar/cancelar follow-up
- [x] Contagem de overdue

### Quick Replies & Stickers
- [x] CRUD de respostas prontas
- [x] CRUD de figurinhas (criação a partir de mensagem recebida)

---

## 4. ESTADO ATUAL DOS TESTES

### Testes existentes: `backend/test/routes.test.cjs`

**Framework:** Node.js built-in `node:test`  
**Tipo:** Integração + API (HTTP real contra servidor em memória com BD de testes isolado)  
**Tamanho:** ~2967 linhas  

#### Cobertura identificada no arquivo de testes:

| # | Descrição do Teste | Tipo |
|---|---|---|
| 1 | Todas as rotas respondem com status correto (401/400/200) | Smoke / API |
| 2 | CORS — origins permitidos e rejeitados | Integração |
| 3 | Métricas de performance: sessões, transferências, fechamento, avaliação | Integração |
| 4 | Avaliação via WhatsApp simples (conversa fechada não é reaberta) | Integração |
| 5 | Status de agente: só o próprio pode mudar, admin bloqueado na rota de agente | API |
| 6 | Perfil: atualização, bloqueio de escalada, duplicidade email/telefone | API |
| 7 | Troca de senha com verificação da senha atual | API |
| 8 | Preferências de som e notificação | API |
| 9 | Login reativa agente OFFLINE → ONLINE | API |
| 10 | Health check e endpoints públicos do webhook | API |
| 11 | Read receipts: staff/cliente separados, não-autorizado bloqueado, GET não marca | API |
| 12 | Contatos com enriquecimento (email, conversas, última interação) | Integração |
| 13 | Visibilidade de tickets: agentes só veem WAITING/IN_PROGRESS, admins veem todos | API |
| 14 | Histórico: agentes só veem os próprios, admins filtram por agente | API |
| 15 | Assumir ticket: setor, direcionamento, race condition | Integração |
| + | (arquivo continua até linha 2967 — estimativa: ~25–35 testes totais) | — |

#### Limitação crítica identificada:

> **O banco configurado em `.env` é SQLite (`file:./dev.db`), mas o test runner exige PostgreSQL.**  
> A variável `TEST_DATABASE_URL` **não está definida** no `.env` de desenvolvimento.  
> Isso impede a execução dos testes sem configuração adicional.

---

## 5. RISCOS IDENTIFICADOS

### 🔴 Críticos

| ID | Risco | Localização | Impacto |
|---|---|---|---|
| R01 | `TEST_DATABASE_URL` ausente no `.env` local — testes não executam sem PostgreSQL | `.env` / `test/routes.test.cjs` | Bloqueia toda a suíte |
| R02 | BD dev usa SQLite mas schema produção usa PostgreSQL — comportamentos podem divergir | `backend/.env` vs `prisma/schema.prisma` | Falsos negativos em dev |
| R03 | Ausência de testes para: bot, uploads, follow-ups, quick replies, stickers, contacts (CRUD), sectors, transfers, notes, tags | — | Funcionalidades críticas sem cobertura |
| R04 | Race condition no `assignTicket` protegida por `updateMany` atômico — sem teste de stress real | `ticket.service.ts` L276-291 | Atendimentos duplicados em alta carga |

### 🟡 Médios

| ID | Risco | Localização |
|---|---|---|
| R05 | `updateUser` usa `updateData: any` perdendo type safety | `auth.service.ts` L379 |
| R06 | Nenhum teste de WebSocket (Socket.IO) | `socket.server.ts` |
| R07 | Nenhum teste E2E de ponta a ponta | — |
| R08 | Cobertura de branches/funções desconhecida (sem nyc/c8 configurado) | `package.json` |
| R09 | Webhook WhatsApp sem validação de assinatura — qualquer origem pode postar | `whatsapp.controller.ts` |
| R10 | Upload de arquivos: falta teste de tipo inválido, tamanho excessivo | `upload.service.ts` |
| R11 | Frontend sem nenhum teste configurado (sem Vitest, sem Testing Library) | `frontend/package.json` |

### 🟢 Baixos

| ID | Risco | Localização |
|---|---|---|
| R12 | `createUser` não valida unicidade de senha mínima | `auth.service.ts` |
| R13 | `readStickerFile` tem validação de path traversal mas não tem teste | `message.service.ts` L248-262 |
| R14 | Sem paginação nas listagens (tickets, mensagens, contatos) | Vários services |

---

## 6. INFRAESTRUTURA DE TESTES ATUAL

### O que existe:
- ✅ Script `npm test` configurado: `npm run build && node --test test/routes.test.cjs`
- ✅ Banco de testes isolado (requer PostgreSQL com `chatz_test`)
- ✅ Reset automático do banco antes dos testes (`prisma migrate reset --force`)
- ✅ Fixtures de dados (sector, users, ticket, messages) criados no `before()`
- ✅ Mock de `global.fetch` para simular Evolution API
- ✅ Sem dependências de ferramentas de terceiros (puro Node.js built-in)

### O que falta:
- ❌ Sem coleta de cobertura (sem `c8`, sem `nyc`, sem `--experimental-coverage`)
- ❌ Sem testes unitários de services isolados (sem mocks de Prisma)
- ❌ Sem testes de WebSocket
- ❌ Sem testes E2E
- ❌ Frontend sem qualquer framework de testes

---

## 7. PRÓXIMOS PASSOS (Etapas 2–6)

| Etapa | Ação |
|---|---|
| **Etapa 2** | Montar matriz de testes com funcionalidades, prioridade e tipo |
| **Etapa 3** | Implementar testes faltantes (por módulo, do mais crítico ao menos crítico) |
| **Etapa 4** | Executar suíte completa e apresentar resultados reais |
| **Etapa 5** | Corrigir bugs encontrados e criar testes de regressão |
| **Etapa 6** | Executar novamente com métricas de cobertura finais |

> **Aguardando autorização para iniciar a Etapa 2 (Planejamento).**
