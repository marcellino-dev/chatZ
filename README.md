# chatZ

Sistema web de atendimento ao cliente com tickets, conversas em tempo real e integração com WhatsApp. Reúne uma interface para atendentes e administradores, uma API de backend e serviços auxiliares de mensageria.

## Funcionalidades

- **Atendimento por tickets:** status, prioridade, canal, atribuição a atendentes e setores.
- **Chat em tempo real:** troca de mensagens, indicação de digitação e salas associadas a cada ticket.
- **WhatsApp:** envio e recebimento de texto e mídia pela Evolution API, com bot de triagem que encaminha o contato ao setor e, depois, a um atendente.
- **Gestão de equipe:** usuários, papéis, setores, participantes e transferências de atendimento.
- **Operação:** contatos, etiquetas, respostas rápidas, figurinhas, notas internas e lembretes de acompanhamento.
- **Resultados:** painel de desempenho e avaliações associadas aos tickets.
- **Anexos:** upload de documentos, imagens, vídeos e áudio nas conversas.

## Tecnologias

| Camada | Tecnologias |
|---|---|
| Frontend | React 19, TypeScript, Vite, Tailwind CSS, Zustand, React Router, Axios, Socket.IO Client |
| Backend | Node.js, Express 5, TypeScript, Socket.IO, Prisma ORM, Zod, JWT, bcryptjs, Multer |
| Banco de dados | PostgreSQL (chatZ e Evolution API em bancos separados) |
| Mensageria | Evolution API (WhatsApp) com PostgreSQL via Docker Compose |
| Qualidade | Oxlint (frontend), Node Test Runner (backend) |

> O PostgreSQL do `docker-compose` da pasta `evolution` é usado pela Evolution API. O backend chatZ tem seu próprio banco PostgreSQL.

## Estrutura do projeto

```
chatZ/
├── backend/      API Express, Socket.IO, Prisma e módulos (auth, bot, whatsapp, uploads, performance)
│   ├── prisma/   schema.prisma e migrations
│   └── src/
├── frontend/     Interface React (chat, tickets, contatos, histórico, setores, usuários, configurações)
└── evolution/    docker-compose da Evolution API (WhatsApp)
```

## Como rodar localmente

### Pré-requisitos

- Node.js e npm
- Docker e Docker Compose

### 1. Backend

```bash
cd backend
npm run db:up
npm install
npx prisma generate
copy .env.example .env
npm run prisma:deploy
npm run dev
```

O Compose do backend cria um PostgreSQL local e um banco separado `chatz_test` para os testes. Revise `.env` (especialmente `DATABASE_URL`) e troque o segredo JWT e a chave da Evolution API.

### 2. Frontend

```bash
cd frontend
npm install
npm run dev
```

A interface fica disponível em `http://localhost:5173`.

### 3. Evolution API (WhatsApp)

```bash
cd evolution
docker compose up -d
```

Depois, conecte o número de WhatsApp pela Evolution API e aponte o webhook para o backend.

## Deploy do backend no Render

O arquivo [`render.yaml`](./render.yaml) define o Web Service, o PostgreSQL gerenciado, as migrações no pre-deploy e um disco persistente para anexos. No dashboard do Render, crie um Blueprint apontando para a raiz deste repositório e informe os valores solicitados:

- `CORS_ORIGINS`: URL exata do frontend publicado (e outras origens necessárias), separadas por vírgula.
- `BASE_URL`: URL pública `https://...onrender.com` do backend.
- `EVOLUTION_API_URL`, `EVOLUTION_API_KEY` e `EVOLUTION_INSTANCE`: instância Evolution API acessível pela internet. O `localhost:8080` do ambiente local não funciona no Render.

O serviço e o disco persistente exigem um plano pago do Render; mantenha uma instância do backend porque os arquivos ficam nesse volume. O Postgres da Evolution API é independente do Postgres do chatZ. Não execute `prisma:seed` em produção: o seed apaga dados operacionais antes de criar registros de demonstração.

Depois que o backend estiver publicado, configure no projeto Vercel do frontend:

```env
VITE_API_URL=https://SUA-API.onrender.com
VITE_SOCKET_URL=https://SUA-API.onrender.com
```

Salve as variáveis e faça um novo deploy do frontend. Verifique `GET https://SUA-API.onrender.com/` (deve responder `status: "ok"`), login, anexos e conexão Socket.IO. O Render aplica `prisma migrate deploy` antes de iniciar a nova versão.

### Banco PostgreSQL e migração de dados

As migrações anteriores do SQLite foram preservadas em `backend/prisma/sqlite-migrations/`; o Render aplica a nova baseline PostgreSQL em `backend/prisma/migrations/`. O Prisma não converte automaticamente os dados do arquivo SQLite local. Se houver dados que precisem ir para produção, planeje e valide uma importação separada antes de apontar o frontend para o novo backend.

Para executar os testes, inicie o PostgreSQL local e use o banco dedicado `chatz_test` configurado em `TEST_DATABASE_URL`. `npm test` recria esse banco; nunca aponte essa variável para um banco com dados que devam ser preservados:

```bash
cd backend
docker compose up -d
npm test
```

## Autenticação

O login usa JWT. As senhas são armazenadas com hash (bcryptjs) e o mesmo token autentica as chamadas HTTP e as conexões em tempo real.

## Autor

Marcelino Souza — [GitHub](https://github.com/marcellino-dev) · [LinkedIn](https://linkedin.com/in/marcelino-dev)
