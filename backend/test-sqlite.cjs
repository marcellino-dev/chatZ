process.env.DATABASE_URL = 'file:./dev.db';
const { PrismaClient } = require('@prisma/client');
const p = new PrismaClient();
p.$connect()
  .then(() => p.sector.count())
  .then(c => { console.log('SQLite ok, sectors:', c); return p.$disconnect(); })
  .catch(e => { console.error('SQLite error:', e.message); process.exit(1); });
