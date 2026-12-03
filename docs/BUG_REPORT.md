# BUG_REPORT.md — Relatório de Bugs: chatZ

> Relatório histórico da implementação Node removida. Não descreve o backend Java atual; valide qualquer item antes de tratá-lo como bug vigente.

> **Data:** 2026-11-19  
> **Versão:** 0.1.0  
> **Status:** Em análise — bugs identificados por análise estática  
> **Auditor:** Engenheiro de QA (IA)  
> **Método:** Análise estática do código-fonte (sem execução)

---

## Resumo Executivo

| Severidade | Quantidade |
|---|---|
| 🔴 Alta | 2 |
| 🟡 Média | 3 |
| 🟢 Baixa | 1 |
| **Total** | **6** |

---

## BUG-001 — `updateUser` usa `any` para dados de atualização (type-unsafe)

| Campo | Valor |
|---|---|
| **ID** | BUG-001 |
| **Severidade** | 🟡 Média |
| **Arquivo** | `backend/src/modules/auth/auth.service.ts` |
| **Linha** | 379 |
| **Status** | Aberto |

### Descrição
A função `updateUser` cria a variável `updateData` com tipo `any`:

```typescript
const updateData: any = { ...data };
```

Isso elimina completamente a segurança de tipos (type safety) do TypeScript. Qualquer campo pode ser adicionado ou modificado em `updateData` sem que o compilador detecte o erro. Se um campo inesperado for incluído acidentalmente (ex: `id`, `createdAt`, `role` via spreading de um payload malicioso), ele será passado diretamente para o `prisma.user.update()` sem resistência.

### Causa Provável
O desenvolvedor usou `any` como solução rápida para evitar conflitos de tipo ao hashear a senha e limpar o `sectorId` condicionalmente, em vez de construir o objeto `updateData` de forma tipada.

### Correção Proposta
Substituir o tipo `any` por um tipo explícito compatível com `Prisma.UserUpdateInput`:

```typescript
import type { Prisma } from '@prisma/client';

const updateData: Prisma.UserUpdateInput = {};

if (data.name !== undefined) updateData.name = data.name;
if (data.email !== undefined) updateData.email = data.email;
if (data.role !== undefined) updateData.role = data.role;
if (data.active !== undefined) updateData.active = data.active;
if (data.password) updateData.password = await bcrypt.hash(data.password, 10);
if (data.role === 'ADMIN') updateData.sector = { disconnect: true };
else if (data.sectorId !== undefined) {
  updateData.sector = data.sectorId
    ? { connect: { id: data.sectorId } }
    : { disconnect: true };
}
```

---

## BUG-002 — `assignTicket` (ADMIN path) não verifica se agente anterior encerrou sessão antes de reatribuir

| Campo | Valor |
|---|---|
| **ID** | BUG-002 |
| **Severidade** | 🔴 Alta |
| **Arquivo** | `backend/src/modules/tickets/ticket.service.ts` |
| **Linhas** | 292–300 |
| **Status** | Aberto |

### Descrição
No fluxo de ADMIN assumindo um ticket (linhas 292–300), o `endAgentTicketSession` é chamado **incondicionalmente** com `ticket.agentId`:

```typescript
} else {
  await prisma.$transaction(async (transaction) => {
    await endAgentTicketSession(transaction, id, ticket.agentId);  // ← ticket.agentId pode ser null
    await transaction.ticket.update({ ... });
    await startAgentTicketSession(transaction, id, user.id);
  });
}
```

Se `ticket.agentId` for `null` (ticket em estado WAITING sendo assumido diretamente por um ADMIN), `endAgentTicketSession` receberá `null` como `agentId`. Dependendo da implementação de `endAgentTicketSession`, isso pode resultar em um erro de runtime, uma query inválida ao banco, ou silenciosamente não fazer nada — mas o comportamento é imprevisível.

### Causa Provável
O caminho do AGENT (linha 276) usa `updateMany` com filtragem atômica que garante que o ticket estava em WAITING antes de assumir. O caminho do ADMIN não faz essa verificação — ele confia que `canAssignTicket` retorna `true` para ADMINs em qualquer situação, mas não garante que `agentId` seja não-nulo antes de chamar `endAgentTicketSession`.

### Correção Proposta
Adicionar verificação condicional antes de encerrar a sessão:

```typescript
} else {
  await prisma.$transaction(async (transaction) => {
    if (ticket.agentId) {
      await endAgentTicketSession(transaction, id, ticket.agentId);
    }
    await transaction.ticket.update({
      where: { id },
      data: { agentId: user.id, status: 'IN_PROGRESS' },
    });
    await startAgentTicketSession(transaction, id, user.id);
  });
}
```

---

## BUG-003 — Webhook WhatsApp sem validação de assinatura HMAC

| Campo | Valor |
|---|---|
| **ID** | BUG-003 |
| **Severidade** | 🔴 Alta |
| **Arquivo** | `backend/src/modules/whatsapp/whatsapp.controller.ts` |
| **Linhas** | 7–88 |
| **Status** | Aberto |

### Descrição
O endpoint `POST /whatsapp/webhook` processa qualquer payload recebido sem validar a origem da requisição. Não há verificação de assinatura HMAC, token de acesso, ou qualquer mecanismo de autenticação. Qualquer cliente HTTP pode enviar payloads arbitrários para este endpoint, forjando mensagens de WhatsApp:

```typescript
export async function webhook(req: Request, res: Response) {
  try {
    const body = req.body;
    // Nenhuma verificação de assinatura aqui
    const event = body.event;
    // ... processa diretamente
```

Isso permite:
1. **Spam**: criação de conversas e tickets fictícios em massa
2. **Injeção de mensagens**: envio de mensagens falsas de qualquer número
3. **Sobrecarga**: requisições de DoS que disparam todo o fluxo do bot

### Causa Provável
A validação de assinatura foi omitida provavelmente para facilitar o desenvolvimento e testes locais, mas não foi adicionada antes de ir para produção.

### Correção Proposta
Implementar validação de assinatura HMAC-SHA256 usando o `EVOLUTION_API_KEY` como segredo:

```typescript
import { createHmac, timingSafeEqual } from 'node:crypto';

export async function webhook(req: Request, res: Response) {
  const signature = req.headers['x-webhook-signature'] as string;
  const secret = env.EVOLUTION_API_KEY;

  if (signature && secret) {
    const expected = createHmac('sha256', secret)
      .update(JSON.stringify(req.body))
      .digest('hex');
    const expectedBuf = Buffer.from(`sha256=${expected}`);
    const receivedBuf = Buffer.from(signature);

    if (
      expectedBuf.length !== receivedBuf.length ||
      !timingSafeEqual(expectedBuf, receivedBuf)
    ) {
      return res.status(401).json({ error: 'Invalid signature' });
    }
  }
  // ... resto do handler
}
```

> **Nota:** O formato exato do header depende da documentação da Evolution API. Verificar qual header e algoritmo ela usa.

---

## BUG-004 — `JWT_EXPIRES_IN` sem valor padrão seguro e sem validação de formato

| Campo | Valor |
|---|---|
| **ID** | BUG-004 |
| **Severidade** | 🟡 Média |
| **Arquivo** | `backend/src/utils/jwt.ts` e `backend/src/config/env.ts` |
| **Linhas** | `jwt.ts` L10–12; `env.ts` L9 |
| **Status** | Aberto |

### Descrição
O valor `JWT_EXPIRES_IN` é definido com default `'7d'` (7 dias) no schema Zod:

```typescript
JWT_EXPIRES_IN: z.string().default('7d'),
```

E usado diretamente no `signToken`:

```typescript
return jwt.sign(payload, env.JWT_SECRET, {
  expiresIn: env.JWT_EXPIRES_IN as SignOptions['expiresIn'],
});
```

Dois problemas:
1. **7 dias é um período longo** para tokens de autenticação sem mecanismo de refresh token ou revogação. Um token roubado permanece válido por 7 dias, sem como invalidá-lo antes do vencimento.
2. **Cast forçado `as SignOptions['expiresIn']`**: se `JWT_EXPIRES_IN` for definido como um valor inválido (ex: `"abc"`, `"infinito"`), `jsonwebtoken` lançará um erro em runtime que não é capturado pelo schema Zod.

### Causa Provável
Falta de validação de formato no schema Zod e ausência de refresh token na arquitetura.

### Correção Proposta
1. Adicionar validação de formato no schema Zod (ou reduzir o default para `'8h'`):

```typescript
JWT_EXPIRES_IN: z.string()
  .regex(/^\d+[smhd]$|^\d+$/, 'JWT_EXPIRES_IN deve ser "Xs", "Xm", "Xh", "Xd" ou número de segundos')
  .default('8h'),
```

2. Planejar implementação de refresh token para permitir revogação sem forçar logout imediato.

---

## BUG-005 — `listTickets` para AGENT ignora filtro de `status` quando `query.mine` é `true`

| Campo | Valor |
|---|---|
| **ID** | BUG-005 |
| **Severidade** | 🟡 Média |
| **Arquivo** | `backend/src/modules/tickets/ticket.service.ts` |
| **Linhas** | 83–113 |
| **Status** | Aberto |

### Descrição
Quando um AGENT consulta com `mine=true`, apenas `agentId` é filtrado. O filtro de status restrito (`WAITING | IN_PROGRESS`) é aplicado logo depois independentemente:

```typescript
if (user.role === 'AGENT') {
  if (query.mine) {
    where.agentId = user.id;
  } else { ... }

  const agentVisibleStatuses = ['WAITING', 'IN_PROGRESS'];
  if (query.status && !agentVisibleStatuses.includes(query.status)) {
    return [];  // ← retorna array vazio silenciosamente
  }
  where.status = query.status ?? { in: agentVisibleStatuses };
}
```

O problema é que um AGENT que estava atendendo um ticket que foi CLOSED/RESOLVED **não consegue ver seus próprios tickets fechados** via `GET /tickets?mine=true`, pois o filtro `agentVisibleStatuses` bloqueia `RESOLVED` e `CLOSED`. Isso pode ser intencional, mas é inconsistente com a existência do endpoint `/tickets/history` que serve exatamente esse propósito — a separação não está documentada nem comunicada ao cliente.

Adicionalmente, a linha 116:
```typescript
if (query.status && user.role !== 'AGENT') where.status = query.status;
```
Sobrescreve o filtro de status para não-AGENT **somente se `query.status` estiver presente**, o que é redundante e potencialmente confuso com a lógica do bloco `if (user.role === 'AGENT')` acima.

### Causa Provável
Lógica de filtragem cresceu incrementalmente sem refatoração, levando a condições sobrepostas e comportamento implícito.

### Correção Proposta
Refatorar a lógica de filtragem de status em um bloco claro e único, com documentação explícita sobre o que cada role pode ver.

---

## BUG-006 — `updateUser` não valida se novo `sectorId` está ativo

| Campo | Valor |
|---|---|
| **ID** | BUG-006 |
| **Severidade** | 🟢 Baixa |
| **Arquivo** | `backend/src/modules/auth/auth.service.ts` |
| **Linhas** | 391–397 |
| **Status** | Aberto |

### Descrição
Ao atualizar um usuário com um novo `sectorId`, o código verifica apenas se o setor existe, mas não verifica se ele está ativo:

```typescript
if (data.sectorId) {
  const sector = await prisma.sector.findUnique({
    where: { id: data.sectorId },
  });
  if (!sector) throw new AppError('Setor não encontrado', 404);
  // ← Não verifica sector.active
}
```

Um setor pode ter sido desativado (soft delete) mas ainda existir no banco. Um AGENT pode ser vinculado a um setor inativo, impossibilitando que ele receba tickets daquele setor.

### Causa Provável
A validação de `active` foi aplicada em outros lugares (ex: `addParticipant` verifica `targetUser.active`) mas esquecida aqui.

### Correção Proposta

```typescript
if (data.sectorId) {
  const sector = await prisma.sector.findUnique({
    where: { id: data.sectorId },
  });
  if (!sector) throw new AppError('Setor não encontrado', 404);
  if (!sector.active) throw new AppError('Setor inativo', 400);
}
```

---

## Histórico de Revisões

| Data | Versão | Descrição |
|---|---|---|
| 2026-11-19 | 1.0.0 | Relatório inicial — análise estática do código-fonte |
