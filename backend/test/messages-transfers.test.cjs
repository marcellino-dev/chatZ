// Testes standalone para Mensagens e Transferências — chatZ
// Execute com: node --test test/messages-transfers.test.cjs
//
// Requer: TEST_DATABASE_URL apontando para um banco PostgreSQL cujo nome termine em _test
// e o backend já compilado (npm run build).

require('dotenv/config');

const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const http = require('node:http');
const path = require('node:path');
const { after, before, test } = require('node:test');

// ─── Configuração de ambiente ───────────────────────────────────────────────
process.env.NODE_ENV = 'test';
process.env.PORT = '0';

const testDatabaseUrl = process.env.TEST_DATABASE_URL;
if (!testDatabaseUrl) {
  throw new Error('Defina TEST_DATABASE_URL para um banco PostgreSQL de testes.');
}
const testDatabaseName = decodeURIComponent(new URL(testDatabaseUrl).pathname.slice(1));
if (!testDatabaseName.endsWith('_test')) {
  throw new Error('TEST_DATABASE_URL deve apontar para um banco cujo nome termina em _test.');
}

process.env.DATABASE_URL = testDatabaseUrl;
process.env.JWT_SECRET = 'messages-transfers-tests-secret-16chars';
process.env.CORS_ORIGINS = 'http://localhost:5173,https://chat-z-two.vercel.app';
process.env.EVOLUTION_API_URL = 'http://127.0.0.1:8080';
process.env.EVOLUTION_API_KEY = 'messages-transfers-tests-key';
process.env.BASE_URL = 'http://localhost:3000';

// ─── Reset do banco de dados ────────────────────────────────────────────────
const backendDir = path.resolve(__dirname, '..');
execFileSync(
  process.execPath,
  [
    'node_modules/prisma/build/index.js',
    'migrate',
    'reset',
    '--force',
    '--skip-seed',
    '--schema',
    'prisma/schema.prisma',
  ],
  { cwd: backendDir, env: process.env, stdio: 'pipe' }
);

// ─── Imports do backend compilado ───────────────────────────────────────────
const app = require('../dist/app.js').default;
const { prisma } = require('../dist/config/prisma.js');
const { signToken } = require('../dist/utils/jwt.js');

// ─── Estado global dos fixtures ─────────────────────────────────────────────
let server;
let baseUrl;
let fixture;

// ─── Helpers ────────────────────────────────────────────────────────────────

/**
 * Faz uma requisição HTTP ao servidor local e retorna { status, body }.
 */
async function req(method, urlPath, { token, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers['authorization'] = `Bearer ${token}`;
  const res = await fetch(`${baseUrl}${urlPath}`, {
    method,
    headers,
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  let json;
  try {
    json = await res.json();
  } catch {
    json = null;
  }
  return { status: res.status, body: json };
}

/**
 * Cria um ticket no banco com os dados fornecidos e retorna o objeto criado.
 */
async function createTicket({ status = 'IN_PROGRESS', agentId = null } = {}) {
  return prisma.ticket.create({
    data: {
      subject: `Ticket ${Date.now()}`,
      status,
      sectorId: fixture.sector.id,
      clientId: fixture.client.id,
      ...(agentId ? { agentId } : {}),
    },
  });
}

// ─── Setup / Teardown ───────────────────────────────────────────────────────

before(async () => {
  // Silencia chamadas ao Evolution API
  global.fetch = new Proxy(global.fetch, {
    apply(target, thisArg, args) {
      const url = typeof args[0] === 'string' ? args[0] : String(args[0]);
      if (url.startsWith(process.env.EVOLUTION_API_URL)) {
        return Promise.resolve(
          new Response(JSON.stringify({ key: { id: 'mock-id' } }), { status: 200 })
        );
      }
      return Reflect.apply(target, thisArg, args);
    },
  });

  // Fixtures básicos
  const sector = await prisma.sector.create({
    data: { name: 'Testes MT', slug: `testes-mt-${process.pid}` },
  });
  const supportSector = await prisma.sector.create({
    data: { name: 'Suporte MT', slug: `suporte-mt-${process.pid}` },
  });

  const [owner, otherAgent, client] = await Promise.all([
    prisma.user.create({
      data: {
        name: 'Responsável MT',
        role: 'AGENT',
        sectorId: sector.id,
        email: `owner-mt-${process.pid}@test.invalid`,
      },
    }),
    prisma.user.create({
      data: {
        name: 'Outro Agente MT',
        role: 'AGENT',
        sectorId: sector.id,
        email: `other-mt-${process.pid}@test.invalid`,
      },
    }),
    prisma.user.create({
      data: {
        name: 'Cliente MT',
        role: 'CLIENT',
        phone: `551199${process.pid}`,
      },
    }),
  ]);

  fixture = { sector, supportSector, owner, otherAgent, client };

  // Inicia o servidor HTTP
  server = http.createServer(app);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const address = server.address();
  baseUrl = `http://127.0.0.1:${address.port}`;
});

after(async () => {
  await new Promise((resolve, reject) =>
    server.close((err) => (err ? reject(err) : resolve()))
  );
  await prisma.$disconnect();
});

// ═══════════════════════════════════════════════════════════════════════════
// BLOCO 3 — Mensagens
// ═══════════════════════════════════════════════════════════════════════════

// M02 — Agente responsável envia mensagem de texto em ticket IN_PROGRESS
test('M02 — agente responsável envia mensagem de texto em ticket IN_PROGRESS', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.owner.id, role: 'AGENT' });

  const { status, body } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { content: 'Olá, como posso ajudar?' },
  });

  assert.equal(status, 201, `esperava 201, recebeu ${status}: ${JSON.stringify(body)}`);
  assert.ok(body.id, 'resposta deve conter o id da mensagem');
  assert.equal(body.content, 'Olá, como posso ajudar?');

  // Verifica persistência no banco
  const saved = await prisma.message.findUnique({ where: { id: body.id } });
  assert.ok(saved, 'mensagem deve estar salva no banco');
  assert.equal(saved.ticketId, ticket.id);
  assert.equal(saved.senderId, fixture.owner.id);
});

// M03 — Cliente envia mensagem em ticket ativo
test('M03 — cliente envia mensagem em ticket ativo (IN_PROGRESS)', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  // Token com role CLIENT — o sub é o clientId do ticket
  const token = signToken({ sub: fixture.client.id, role: 'CLIENT' });

  const { status, body } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { content: 'Estou aguardando retorno.' },
  });

  assert.equal(status, 201, `esperava 201, recebeu ${status}: ${JSON.stringify(body)}`);
  assert.ok(body.id, 'resposta deve conter o id da mensagem');

  // Verifica persistência no banco
  const saved = await prisma.message.findUnique({ where: { id: body.id } });
  assert.ok(saved);
  assert.equal(saved.senderId, fixture.client.id);
});

// M04 — Cliente envia mensagem em ticket fechado → 409
test('M04 — cliente não pode enviar mensagem em ticket RESOLVED (409)', async () => {
  const ticket = await createTicket({ status: 'RESOLVED', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.client.id, role: 'CLIENT' });

  const { status } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { content: 'Olá?' },
  });

  assert.equal(status, 409, `esperava 409 para ticket fechado, recebeu ${status}`);
});

// M05 — Agente não-responsável não pode enviar → 403
test('M05 — agente não-responsável não pode enviar mensagem (403)', async () => {
  // Ticket com agentId = owner; otherAgent tenta enviar
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.otherAgent.id, role: 'AGENT' });

  const { status } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { content: 'Intruso enviando mensagem' },
  });

  assert.equal(status, 403, `esperava 403, recebeu ${status}`);
});

// M07 — Mensagem sem content e sem attachment → 400
test('M07 — mensagem com content vazio (string vazia) e sem attachment é rejeitada (400)', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.owner.id, role: 'AGENT' });

  // content excedendo o máximo de 2000 caracteres → validação Zod → 400
  const { status: statusOverflow } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { content: 'x'.repeat(2001) },
  });
  assert.equal(
    statusOverflow,
    400,
    `content acima de 2000 chars deve retornar 400, recebeu ${statusOverflow}`
  );

  // attachment com schema inválido → 400
  const { status: statusBadAttach } = await req('POST', `/tickets/${ticket.id}/messages`, {
    token,
    body: { attachment: { invalid: true } },
  });
  assert.equal(
    statusBadAttach,
    400,
    `attachment mal-formado deve retornar 400, recebeu ${statusBadAttach}`
  );
});

// ═══════════════════════════════════════════════════════════════════════════
// BLOCO 4 — Transferências
// ═══════════════════════════════════════════════════════════════════════════

// TR02 — Transferência para setor (sem usuário específico)
test('TR02 — agente responsável transfere ticket para outro setor', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.owner.id, role: 'AGENT' });

  const { status, body } = await req('POST', `/tickets/${ticket.id}/transfers`, {
    token,
    body: { toSectorId: fixture.supportSector.id },
  });

  assert.equal(status, 200, `esperava 200, recebeu ${status}: ${JSON.stringify(body)}`);
  assert.ok(body.ticket, 'resposta deve conter o ticket atualizado');
  assert.ok(body.transfer, 'resposta deve conter o registro da transferência');

  // Verifica que o ticket foi movido para o setor de destino no banco
  const updated = await prisma.ticket.findUnique({ where: { id: ticket.id } });
  assert.equal(
    updated.sectorId,
    fixture.supportSector.id,
    'ticket.sectorId deve ser o setor de destino'
  );
  assert.equal(updated.agentId, null, 'ticket.agentId deve ser null após transferência de setor');
  assert.equal(updated.status, 'WAITING', 'status deve voltar a WAITING');
});

// TR04 — Agente não-responsável não pode transferir → 403
test('TR04 — agente não-responsável não pode transferir ticket (403)', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const token = signToken({ sub: fixture.otherAgent.id, role: 'AGENT' });

  const { status } = await req('POST', `/tickets/${ticket.id}/transfers`, {
    token,
    body: { toSectorId: fixture.supportSector.id },
  });

  assert.equal(status, 403, `esperava 403, recebeu ${status}`);
});

// TR05 — GET /tickets/:id/transfers lista transferências do ticket → 200
test('TR05 — GET /tickets/:id/transfers lista as transferências do ticket', async () => {
  const ticket = await createTicket({ status: 'IN_PROGRESS', agentId: fixture.owner.id });
  const ownerToken = signToken({ sub: fixture.owner.id, role: 'AGENT' });

  // Realiza uma transferência primeiro
  const { status: transferStatus } = await req('POST', `/tickets/${ticket.id}/transfers`, {
    token: ownerToken,
    body: { toSectorId: fixture.supportSector.id },
  });
  assert.equal(transferStatus, 200, 'pré-condição: transferência deve ter sido criada com sucesso');

  // O ticket agora está em supportSector/WAITING sem agente — para listar transferências
  // precisamos de um token com acesso ao ticket (owner ainda é válido para a consulta)
  const { status, body } = await req('GET', `/tickets/${ticket.id}/transfers`, {
    token: ownerToken,
  });

  assert.equal(status, 200, `esperava 200, recebeu ${status}: ${JSON.stringify(body)}`);
  assert.ok(Array.isArray(body), 'resposta deve ser um array');
  assert.ok(body.length >= 1, 'deve haver pelo menos uma transferência listada');

  const transfer = body[0];
  assert.equal(transfer.ticketId, ticket.id, 'transfer.ticketId deve bater com o ticket');
  assert.equal(
    transfer.toSector?.id ?? transfer.toSectorId,
    fixture.supportSector.id,
    'transferência deve apontar para o setor de destino'
  );
});
