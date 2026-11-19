# TEST_PLAN.md — Plano de Testes: chatZ

> **Data:** 2026-11-19  
> **Baseado em:** QA_AUDIT.md (Etapa 1)

---

## Legenda de Prioridade

| Prioridade | Significado |
|---|---|
| 🔴 P1 | Crítico — falha impacta usuários em produção |
| 🟡 P2 | Importante — cobre funcionalidade core |
| 🟢 P3 | Desejável — cobertura complementar |

---

## Matriz de Testes

### Módulo: AUTH

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| A01 | Login | Credenciais válidas → 200 + token + user sem password | API | 🔴 P1 | ✅ Existente |
| A02 | Login | Email inválido → 401 | API | 🔴 P1 | ✅ Existente |
| A03 | Login | Senha incorreta → 401 | API | 🔴 P1 | ✅ Existente |
| A04 | Login | Usuário inativo → 401 | API | 🔴 P1 | ⬜ Novo |
| A05 | Login | Agente OFFLINE → reativa para ONLINE | API | 🟡 P2 | ✅ Existente |
| A06 | Login | Cliente sem senha → 401 | API | 🔴 P1 | ⬜ Novo |
| A07 | GET /auth/me | Token válido → retorna perfil | API | 🔴 P1 | ✅ Existente |
| A08 | GET /auth/me | Sem token → 401 | Smoke | 🔴 P1 | ✅ Existente |
| A09 | PATCH /auth/me | Atualiza name, email, phone | API | 🔴 P1 | ✅ Existente |
| A10 | PATCH /auth/me | Não pode alterar role, sectorId, id | API | 🔴 P1 | ✅ Existente |
| A11 | PATCH /auth/me | Email duplicado → 409 | API | 🔴 P1 | ✅ Existente |
| A12 | PATCH /auth/me | Telefone duplicado → 409 | API | 🔴 P1 | ✅ Existente |
| A13 | PATCH /auth/me | Email inválido → 400 | API | 🟡 P2 | ✅ Existente |
| A14 | PATCH /auth/me | Payload vazio → 400 | API | 🟡 P2 | ✅ Existente |
| A15 | PUT /auth/me/status | AGENT muda o próprio status | API | 🔴 P1 | ✅ Existente |
| A16 | PUT /auth/me/status | AGENT não muda status de outro | API | 🔴 P1 | ✅ Existente |
| A17 | PUT /auth/me/status | ADMIN bloqueado → 403 | API | 🔴 P1 | ✅ Existente |
| A18 | PUT /auth/me/status | Status inválido → 400 | API | 🟡 P2 | ✅ Existente |
| A19 | PUT /auth/me/password | Senha atual errada → 400 | API | 🔴 P1 | ✅ Existente |
| A20 | PUT /auth/me/password | Nova senha muito curta → 400 | API | 🔴 P1 | ✅ Existente |
| A21 | PUT /auth/me/password | Troca bem-sucedida → 200 | API | 🔴 P1 | ✅ Existente |
| A22 | PUT /auth/me/password | Login com senha antiga falha após troca | API | 🔴 P1 | ✅ Existente |
| A23 | PATCH /auth/me/preferences | Atualiza notif./som | API | 🟡 P2 | ✅ Existente |
| A24 | PATCH /auth/me/preferences | Som inválido → 400 | API | 🟡 P2 | ✅ Existente |
| A25 | POST /auth/users | ADMIN cria usuário | API | 🔴 P1 | ⬜ Novo |
| A26 | POST /auth/users | AGENT bloqueado → 403 | API | 🔴 P1 | ⬜ Novo |
| A27 | POST /auth/users | Email duplicado → 409 | API | 🔴 P1 | ⬜ Novo |
| A28 | POST /auth/users | Setor inexistente → 404 | API | 🟡 P2 | ⬜ Novo |
| A29 | PATCH /auth/users/:id | ADMIN atualiza usuário | API | 🔴 P1 | ⬜ Novo |
| A30 | PATCH /auth/users/:id | Muda role ADMIN → limpa sectorId | API | 🟡 P2 | ⬜ Novo |
| A31 | DELETE /auth/users/:id | Soft-delete (active=false) | API | 🔴 P1 | ⬜ Novo |
| A32 | DELETE /auth/users/:id | Admin não se auto-desativa → 400 | API | 🔴 P1 | ⬜ Novo |
| A33 | Middleware JWT | Token expirado → 401 | Unitário | 🔴 P1 | ⬜ Novo |
| A34 | Middleware JWT | Token malformado → 401 | Unitário | 🔴 P1 | ⬜ Novo |
| A35 | Middleware JWT | Usuário inativo com token válido → 401 | Integração | 🔴 P1 | ⬜ Novo |

---

### Módulo: TICKETS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| T01 | POST /tickets | Cliente cria ticket → 201 | API | 🔴 P1 | ⬜ Novo |
| T02 | POST /tickets | Agente não pode criar → 403 | API | 🔴 P1 | ⬜ Novo |
| T03 | GET /tickets | Agente vê só WAITING/IN_PROGRESS | API | 🔴 P1 | ✅ Existente |
| T04 | GET /tickets | Admin vê todos os status | API | 🔴 P1 | ✅ Existente |
| T05 | GET /tickets | Agente não vê RESOLVED | API | 🔴 P1 | ✅ Existente |
| T06 | GET /tickets/history | Agente vê só os próprios | API | 🔴 P1 | ✅ Existente |
| T07 | GET /tickets/history | Admin filtra por agente | API | 🟡 P2 | ✅ Existente |
| T08 | GET /tickets/history | Cliente → 403 | API | 🔴 P1 | ✅ Existente |
| T09 | GET /tickets/:id | Acesso negado a ticket de outro agente → 403 | API | 🔴 P1 | ⬜ Novo |
| T10 | PATCH /tickets/:id/assign | Agente assume ticket do seu setor → 200 | Integração | 🔴 P1 | ✅ Existente |
| T11 | PATCH /tickets/:id/assign | Race condition → 200+409 | Integração | 🔴 P1 | ✅ Existente |
| T12 | PATCH /tickets/:id/assign | Ticket direcionado a outro agente → 403 | API | 🔴 P1 | ✅ Existente |
| T13 | PATCH /tickets/:id/assign | Agente sem setor → 403 | API | 🔴 P1 | ✅ Existente |
| T14 | PATCH /tickets/:id/assign | Ticket já assumido → 409 | API | 🔴 P1 | ✅ Existente |
| T15 | PATCH /tickets/:id/status | RESOLVED gera TicketRating + fecha sessão | Integração | 🔴 P1 | ✅ Existente |
| T16 | PATCH /tickets/:id/status | Agente não-responsável → 403 | API | 🔴 P1 | ⬜ Novo |
| T17 | PATCH /tickets/:id/status | Participante pode fechar ticket | API | 🟡 P2 | ⬜ Novo |
| T18 | PATCH /tickets/:id/priority | Atualiza prioridade | API | 🟡 P2 | ⬜ Novo |
| T19 | POST /tickets/:id/participants | Responsável adiciona participante | API | 🟡 P2 | ⬜ Novo |
| T20 | POST /tickets/:id/participants | Usuário inativo → 400 | API | 🟡 P2 | ⬜ Novo |
| T21 | POST /tickets/:id/participants | Duplicado → 409 | API | 🟡 P2 | ⬜ Novo |
| T22 | DELETE /tickets/:id/participants/:userId | Remove participante | API | 🟡 P2 | ⬜ Novo |
| T23 | POST /tickets/:id/notes | Cria nota interna | API | 🟡 P2 | ⬜ Novo |
| T24 | PATCH /tickets/:id/notes/:id | Atualiza nota | API | 🟡 P2 | ⬜ Novo |
| T25 | DELETE /tickets/:id/notes/:id | Deleta nota | API | 🟡 P2 | ⬜ Novo |
| T26 | POST/DELETE /tickets/:id/tags/:id | Adiciona/remove tag | API | 🟡 P2 | ⬜ Novo |

---

### Módulo: MENSAGENS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| M01 | GET /tickets/:id/messages | Lista mensagens do ticket | API | 🔴 P1 | ✅ Existente |
| M02 | POST /tickets/:id/messages | Agente envia mensagem de texto | API | 🔴 P1 | ⬜ Novo |
| M03 | POST /tickets/:id/messages | Cliente envia em ticket ativo | API | 🔴 P1 | ⬜ Novo |
| M04 | POST /tickets/:id/messages | Cliente envia em ticket fechado → 409 | API | 🔴 P1 | ⬜ Novo |
| M05 | POST /tickets/:id/messages | Agente não-responsável → 403 | API | 🔴 P1 | ⬜ Novo |
| M06 | POST /tickets/:id/messages | Participante pode enviar | API | 🟡 P2 | ⬜ Novo |
| M07 | POST /tickets/:id/messages | Mensagem vazia sem anexo | API | 🟡 P2 | ⬜ Novo |
| M08 | POST /tickets/:id/messages/read | Staff marca como lida | API | 🔴 P1 | ✅ Existente |
| M09 | POST /tickets/:id/messages/read | Cliente marca como lida | API | 🔴 P1 | ✅ Existente |
| M10 | POST /tickets/:id/messages/read | Não-autorizado → 403 | API | 🔴 P1 | ✅ Existente |
| M11 | GET /tickets/:id/messages | Não marca mensagens como lidas | API | 🔴 P1 | ✅ Existente |

---

### Módulo: TRANSFERS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| TR01 | POST /tickets/:id/transfers | Transfere para usuário | Integração | 🔴 P1 | ✅ Existente (via performance test) |
| TR02 | POST /tickets/:id/transfers | Transfere para setor | API | 🟡 P2 | ⬜ Novo |
| TR03 | POST /tickets/:id/transfers | Encerra sessão do agente anterior | Integração | 🔴 P1 | ✅ Existente |
| TR04 | POST /tickets/:id/transfers | Não-responsável → 403 | API | 🔴 P1 | ⬜ Novo |
| TR05 | GET /tickets/:id/transfers | Lista transferências | API | 🟡 P2 | ⬜ Novo |

---

### Módulo: CONTACTS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| C01 | GET /contacts | Lista com enriquecimento | Integração | 🟡 P2 | ✅ Existente |
| C02 | POST /contacts | Cria contato | API | 🟡 P2 | ⬜ Novo |
| C03 | PATCH /contacts/:id | Atualiza contato | API | 🟡 P2 | ⬜ Novo |
| C04 | DELETE /contacts/:id | Deleta contato | API | 🟡 P2 | ⬜ Novo |
| C05 | POST /contacts/from-ticket/:id | Cria contato de ticket | API | 🟡 P2 | ⬜ Novo |
| C06 | POST /contacts/:id/start-conversation | Inicia conversa WhatsApp | API | 🟡 P2 | ⬜ Novo |

---

### Módulo: SECTORS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| S01 | GET /sectors | Lista setores | API | 🟡 P2 | ⬜ Novo |
| S02 | POST /sectors | ADMIN cria setor | API | 🟡 P2 | ⬜ Novo |
| S03 | PATCH /sectors/:id | Atualiza setor | API | 🟡 P2 | ⬜ Novo |
| S04 | DELETE /sectors/:id | Deleta setor | API | 🟡 P2 | ⬜ Novo |
| S05 | POST /sectors | AGENT → 403 | API | 🔴 P1 | ⬜ Novo |

---

### Módulo: WHATSAPP / BOT

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| W01 | POST /whatsapp/webhook | Evento não rastreado → { ok:true, ignored:true } | API | 🟡 P2 | ✅ Existente |
| W02 | POST /whatsapp/webhook | Avaliação via WhatsApp reconhecida | Integração | 🔴 P1 | ✅ Existente |
| W03 | POST /whatsapp/webhook | Avaliação duplicada → "já recebida" | Integração | 🔴 P1 | ✅ Existente |
| W04 | POST /whatsapp/webhook | Novo contato inicia fluxo de bot | Integração | 🔴 P1 | ⬜ Novo |
| W05 | POST /whatsapp/webhook | Mensagem duplicada (mesmo remoteJid) | Integração | 🔴 P1 | ⬜ Novo |
| W06 | POST /bot/simulate | Simula fluxo do bot | API | 🟡 P2 | ⬜ Novo |
| W07 | Webhook | Payload inválido / malformado | API | 🟡 P2 | ⬜ Novo |

---

### Módulo: PERFORMANCE

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| P01 | GET /performance/mine | Métricas do período | Integração | 🔴 P1 | ✅ Existente |
| P02 | GET /performance/mine/daily | Métricas diárias com timezone | Integração | 🔴 P1 | ✅ Existente |
| P03 | GET /performance/mine/recent | Atividade recente com limit | Integração | 🔴 P1 | ✅ Existente |
| P04 | captureTicketRating | Avaliação válida salva e obrigado | Unitário | 🔴 P1 | ✅ Existente |
| P05 | captureTicketRating | Avaliação duplicada bloqueada | Unitário | 🔴 P1 | ✅ Existente |

---

### Módulo: UPLOADS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| U01 | POST /uploads | Upload de imagem válida | API | 🟡 P2 | ⬜ Novo |
| U02 | POST /uploads | Sem arquivo → 400 | API | 🟡 P2 | ⬜ Novo |
| U03 | readStickerFile | Path traversal bloqueado | Unitário | 🔴 P1 | ⬜ Novo |

---

### Módulo: FOLLOW-UPS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| F01 | POST /follow-ups | Cria follow-up | API | 🟡 P2 | ⬜ Novo |
| F02 | PATCH /follow-ups/:id | Atualiza follow-up | API | 🟡 P2 | ⬜ Novo |
| F03 | POST /follow-ups/:id/complete | Completa | API | 🟡 P2 | ⬜ Novo |
| F04 | POST /follow-ups/:id/cancel | Cancela | API | 🟡 P2 | ⬜ Novo |
| F05 | GET /follow-ups/mine/overdue-count | Conta overdue | API | 🟢 P3 | ⬜ Novo |

---

### Módulo: QUICK REPLIES & STICKERS

| ID | Funcionalidade | Cenário | Tipo | Prioridade | Status |
|---|---|---|---|---|---|
| Q01 | GET /quick-replies | Lista respostas prontas | API | 🟢 P3 | ⬜ Novo |
| Q02 | POST /quick-replies | Cria resposta pronta | API | 🟢 P3 | ⬜ Novo |
| Q03 | PATCH /quick-replies/:id | Atualiza | API | 🟢 P3 | ⬜ Novo |
| Q04 | DELETE /quick-replies/:id | Deleta | API | 🟢 P3 | ⬜ Novo |
| Q05 | POST /stickers/from-message | Cria figurinha de mensagem | API | 🟢 P3 | ⬜ Novo |

---

## Resumo

| Categoria | Total | Existente | Novo a criar |
|---|---|---|---|
| Auth | 35 | 18 | 17 |
| Tickets | 26 | 12 | 14 |
| Mensagens | 11 | 6 | 5 |
| Transfers | 5 | 2 | 3 |
| Contacts | 6 | 1 | 5 |
| Sectors | 5 | 0 | 5 |
| WhatsApp/Bot | 7 | 4 | 3 |
| Performance | 5 | 5 | 0 |
| Uploads | 3 | 0 | 3 |
| Follow-ups | 5 | 0 | 5 |
| Quick Replies/Stickers | 5 | 0 | 5 |
| **Total** | **113** | **48** | **65** |

---

## Ordem de Implementação (por prioridade)

1. **Bloco 1 (P1 - Auth):** A04, A06, A25–A32, A33–A35
2. **Bloco 2 (P1 - Tickets):** T01, T02, T09, T16, T17
3. **Bloco 3 (P1 - Mensagens):** M02–M07
4. **Bloco 4 (P1 - Transfers):** TR02, TR04, TR05
5. **Bloco 5 (P1 - WhatsApp):** W04, W05, W07
6. **Bloco 6 (P2 - Setores):** S01–S05
7. **Bloco 7 (P2 - Contacts):** C02–C06
8. **Bloco 8 (P2 - Tickets restantes):** T18–T26
9. **Bloco 9 (P2/P3 - Follow-ups, QR, Stickers, Uploads)**
