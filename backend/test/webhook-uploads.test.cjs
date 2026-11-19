/**
 * webhook-uploads.test.cjs
 *
 * Bloco 5 — WhatsApp/Bot (W04, W05, W06, W07)
 * Bloco 6 — Uploads      (U01, U02, U03)
 *
 * Run (requires TEST_DATABASE_URL):
 *   node --test test/webhook-uploads.test.cjs
 */

require('dotenv/config');

const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const http = require('node:http');
const path = require('node:path');
const { after, before, test } = require('node:test');

// ──────────────────────────────────────────────────────────────
// Environment bootstrap (same pattern as routes.test.cjs)
// ──────────────────────────────────────────────────────────────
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
process.env.JWT_SECRET = 'webhook-uploads-tests-secret-16ch';
process.env.CORS_ORIGINS = 'http://localhost:5173,https://chat-z-two.vercel.app';
process.env.EVOLUTION_API_URL = 'http://127.0.0.1:8080';
process.env.EVOLUTION_API_KEY = 'webhook-uploads-tests-key';

const backendDir = path.resolve(__dirname, '..');

// Reset & migrate the test database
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

const app = require('../dist/app.js').default;
const { prisma } = require('../dist/config/prisma.js');
const { signToken } = require('../dist/utils/jwt.js');

let server;
let baseUrl;
let fixture;

// ──────────────────────────────────────────────────────────────
// Setup / teardown
// ──────────────────────────────────────────────────────────────
before(async () => {
  const sector = await prisma.sector.create({
    data: { name: 'WebhookTests', slug: `webhook-${process.pid}` },
  });

  const agent = await prisma.user.create({
    data: {
      name: 'Agente Webhook',
      role: 'AGENT',
      sectorId: sector.id,
      email: `agent-wh-${process.pid}@test.invalid`,
    },
  });

  const client = await prisma.user.create({
    data: {
      name: 'Cliente Webhook',
      role: 'CLIENT',
      phone: `5511${process.pid}0001`,
    },
  });

  const ticket = await prisma.ticket.create({
    data: {
      subject: 'Ticket para testes de webhook',
      status: 'IN_PROGRESS',
      sectorId: sector.id,
      clientId: client.id,
      agentId: agent.id,
    },
  });

  fixture = { sector, agent, client, ticket };

  server = http.createServer(app);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const address = server.address();
  baseUrl = `http://127.0.0.1:${address.port}`;
});

after(async () => {
  await new Promise((resolve, reject) => {
    server.close((err) => (err ? reject(err) : resolve()));
  });
  await prisma.$disconnect();
});

// ──────────────────────────────────────────────────────────────
// Helper — post a webhook payload, using originalFetch to bypass
// any global.fetch mock we install for the Evolution API stub.
// ──────────────────────────────────────────────────────────────
function postWebhook(originalFetch, body) {
  return originalFetch(`${baseUrl}/whatsapp/webhook`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });
}

// ──────────────────────────────────────────────────────────────
// W04 — Novo contato desconhecido inicia fluxo de bot
// ──────────────────────────────────────────────────────────────
test('W04 — unknown phone triggers bot flow and creates a Conversation', async () => {
  const unknownPhone = `5521${process.pid}9001`;
  const originalFetch = global.fetch;

  // Stub the Evolution API so the bot can send WhatsApp messages without a
  // real server.
  global.fetch = async (input, init) => {
    const url = String(input);
    if (url.startsWith('http://127.0.0.1:8080/')) {
      return new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    return originalFetch(input, init);
  };

  let res;
  try {
    res = await postWebhook(originalFetch, {
      event: 'messages.upsert',
      data: {
        key: { fromMe: false, remoteJid: `${unknownPhone}@s.whatsapp.net` },
        messageType: 'conversation',
        message: { conversation: 'Olá, preciso de ajuda' },
        messageTimestamp: Math.floor(Date.now() / 1000),
      },
    });
  } finally {
    global.fetch = originalFetch;
  }

  assert.equal(res.status, 200);

  // A Conversation record must have been created for the new contact.
  const conversation = await prisma.conversation.findUnique({
    where: { phone: unknownPhone },
  });
  assert.ok(conversation, 'Conversation deve ter sido criada para o novo contato');
});

// ──────────────────────────────────────────────────────────────
// W05 — Duplicate remoteJid in a short window → single Conversation
// ──────────────────────────────────────────────────────────────
test('W05 — duplicate webhook for the same remoteJid does not create a second Conversation', async () => {
  const phone = `5521${process.pid}9002`;
  const originalFetch = global.fetch;

  global.fetch = async (input, init) => {
    if (String(input).startsWith('http://127.0.0.1:8080/')) {
      return new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    return originalFetch(input, init);
  };

  const payload = {
    event: 'messages.upsert',
    data: {
      key: { fromMe: false, remoteJid: `${phone}@s.whatsapp.net` },
      messageType: 'conversation',
      message: { conversation: 'Primeira mensagem' },
      messageTimestamp: Math.floor(Date.now() / 1000),
    },
  };

  try {
    // Fire two identical webhooks back-to-back (simulating a duplicate delivery).
    const [r1, r2] = await Promise.all([
      postWebhook(originalFetch, payload),
      postWebhook(originalFetch, payload),
    ]);
    assert.equal(r1.status, 200);
    assert.equal(r2.status, 200);
  } finally {
    global.fetch = originalFetch;
  }

  // Only one Conversation should exist for this phone.
  const count = await prisma.conversation.count({ where: { phone } });
  assert.equal(count, 1, 'Deve existir apenas uma Conversation para o phone duplicado');
});

// ──────────────────────────────────────────────────────────────
// W07 — Malformed / invalid webhook payloads are tolerated
// ──────────────────────────────────────────────────────────────
test('W07 — empty body {} returns 200 with { ok: true, ignored: true }', async () => {
  const res = await fetch(`${baseUrl}/whatsapp/webhook`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({}),
  });
  assert.equal(res.status, 200);
  const json = await res.json();
  assert.equal(json.ok, true);
  assert.equal(json.ignored, true);
});

test('W07b — body with event: null returns 200 (tolerant)', async () => {
  const res = await fetch(`${baseUrl}/whatsapp/webhook`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ event: null }),
  });
  assert.equal(res.status, 200);
  const json = await res.json();
  assert.equal(json.ok, true);
});

// ──────────────────────────────────────────────────────────────
// W06 — POST /bot/simulate smoke test
// bot.routes.ts only registers /simulate when NODE_ENV !== 'production'.
// We set NODE_ENV='test' above, so the route is available.
// ──────────────────────────────────────────────────────────────
test('W06 — POST /bot/simulate with valid sector responds 200', async () => {
  const originalFetch = global.fetch;

  // Stub Evolution API so bot replies don't fail.
  global.fetch = async (input, init) => {
    if (String(input).startsWith('http://127.0.0.1:8080/')) {
      return new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    return originalFetch(input, init);
  };

  let res;
  try {
    res = await originalFetch(`${baseUrl}/bot/simulate`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        phone: `5511${process.pid}9900`,
        message: 'Preciso de suporte',
      }),
    });
  } finally {
    global.fetch = originalFetch;
  }

  // The endpoint must exist and respond (200 or any non-5xx success).
  assert.ok(
    res.status >= 200 && res.status < 300,
    `Esperado status 2xx, recebido ${res.status}`
  );
});

// ──────────────────────────────────────────────────────────────
// U01 — Valid PNG upload returns url, filename, type='image'
// ──────────────────────────────────────────────────────────────
test('U01 — uploading a valid PNG returns 201 with url, filename and type=image', async () => {
  const agentToken = signToken({ sub: fixture.agent.id, role: 'AGENT' });

  // 1×1 transparent PNG (base64-encoded).
  const pngBase64 =
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/lWQAAAAASUVORK5CYII=';
  const pngBuffer = Buffer.from(pngBase64, 'base64');

  const formData = new FormData();
  formData.append(
    'file',
    new Blob([pngBuffer], { type: 'image/png' }),
    'test-image.png'
  );

  const res = await fetch(`${baseUrl}/uploads`, {
    method: 'POST',
    headers: { authorization: `Bearer ${agentToken}` },
    body: formData,
  });

  assert.equal(res.status, 201);
  const body = await res.json();
  assert.ok(body.url, 'Resposta deve ter campo url');
  assert.ok(body.filename, 'Resposta deve ter campo filename');
  assert.equal(body.type, 'image', 'type deve ser "image" para PNG');
});

// ──────────────────────────────────────────────────────────────
// U02 — Upload without a file field returns 400
// ──────────────────────────────────────────────────────────────
test('U02 — POST /uploads without file field returns 400', async () => {
  const agentToken = signToken({ sub: fixture.agent.id, role: 'AGENT' });

  // Send a FormData with an unrelated field — no 'file'.
  const formData = new FormData();
  formData.append('description', 'sem arquivo');

  const res = await fetch(`${baseUrl}/uploads`, {
    method: 'POST',
    headers: { authorization: `Bearer ${agentToken}` },
    body: formData,
  });

  assert.equal(res.status, 400);
  const body = await res.json();
  assert.ok(body.error, 'Resposta de erro deve ter campo "error"');
});

// ──────────────────────────────────────────────────────────────
// U03 — readStickerFile path-traversal protection (via HTTP API)
//
// readStickerFile is a private helper inside message.service.ts and is NOT
// exported by the dist build (only listMessages, markMessagesRead and
// sendMessage are exported).  We therefore test its path-traversal guard
// through the sendMessage HTTP endpoint: POSTing a message with an attachment
// whose filename or url contains path-traversal sequences must be rejected.
// ──────────────────────────────────────────────────────────────
test('U03 — sticker attachment with path-traversal filename is rejected (400 or 422)', async () => {
  const agentToken = signToken({ sub: fixture.agent.id, role: 'AGENT' });
  const headers = {
    authorization: `Bearer ${agentToken}`,
    'content-type': 'application/json',
  };

  // Case 1: filename contains directory traversal segments.
  const res1 = await fetch(
    `${baseUrl}/tickets/${fixture.ticket.id}/messages`,
    {
      method: 'POST',
      headers,
      body: JSON.stringify({
        content: '',
        attachment: {
          url: '/uploads/../../../etc/passwd',
          filename: '../../../etc/passwd',
          originalName: '../../../etc/passwd',
          mimetype: 'image/webp',
          size: 1024,
          type: 'image',
          sticker: true,
        },
      }),
    }
  );
  assert.ok(
    res1.status === 400 || res1.status === 422,
    `Esperado 400 ou 422 para path traversal, recebido ${res1.status}`
  );

  // Case 2: URL-encoded traversal.
  const res2 = await fetch(
    `${baseUrl}/tickets/${fixture.ticket.id}/messages`,
    {
      method: 'POST',
      headers,
      body: JSON.stringify({
        content: '',
        attachment: {
          url: '/uploads/..%2F..%2F..%2Fetc%2Fpasswd',
          filename: '..%2F..%2Fpasswd',
          originalName: 'malicious.webp',
          mimetype: 'image/webp',
          size: 512,
          type: 'image',
          sticker: true,
        },
      }),
    }
  );
  assert.ok(
    res2.status === 400 || res2.status === 422,
    `Esperado 400 ou 422 para URL-encoded traversal, recebido ${res2.status}`
  );
});
