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
| Backend principal | Java 17, Spring Boot 3.5, Spring Web, Spring Security, Validation, JDBC, Flyway, PostgreSQL, Netty Socket.IO, JWT HS256, BCrypt |
| Banco de dados | PostgreSQL (chatZ e Evolution API em bancos separados) |
| Mensageria | Evolution API (WhatsApp) com PostgreSQL via Docker Compose |
| Qualidade | Maven, JUnit 5, Mockito, Oxlint (frontend) |

> O PostgreSQL do `docker-compose` da pasta `evolution` é usado pela Evolution API. O backend chatZ tem seu próprio banco PostgreSQL.

## Estrutura do projeto

```
chatZ/
├── backend-java/ Backend oficial Spring Boot (Domain, Application, Adapters), Flyway e Docker Compose
├── frontend/     Interface React (chat, tickets, contatos, histórico, setores, usuários, configurações)
└── evolution/    Docker Compose da Evolution API (WhatsApp)
```

## Como rodar localmente

### Pré-requisitos

- Node.js e npm
- JDK 17 e Maven
- Docker e Docker Compose

### 1. Banco e backend Java

```powershell
cd backend-java
if (!(Test-Path .env)) { Copy-Item .env.example .env }
docker compose up -d
$env:CHTZ_PORT = "3001"
mvn spring-boot:run
```

Flyway cria o schema em bancos novos e aplica baseline aos bancos existentes. O
Compose Java reutiliza o volume `backend_chatz_postgres_data`; não use
`docker compose down -v` se quiser preservar o banco. Se ainda houver um
container PostgreSQL antigo usando a porta `5434`, pare-o sem remover o volume
antes de iniciar o Compose Java. Revise `.env`, especialmente `DATABASE_URL`,
`JWT_SECRET` e a chave da Evolution.

### 2. Frontend

```powershell
cd frontend
npm install
npm run dev
```

A interface fica disponível em `http://localhost:5173`. Em desenvolvimento, o
proxy Vite envia API e uploads para Java na porta `3001`; Socket.IO usa `3002`.
Para um backend remoto, configure `VITE_API_URL` e `VITE_SOCKET_URL`.

### 3. Evolution API (WhatsApp)

```bash
cd evolution
docker compose up -d
```

Depois, conecte o número de WhatsApp pela Evolution API e configure a instância
`chatz` para enviar `MESSAGES_UPSERT` a
`http://host.docker.internal:3001/whatsapp/webhook`.

## Deploy no Render e Vercel

O arquivo [`render.yaml`](./render.yaml) define o backend Java em Docker, o
PostgreSQL gerenciado e um disco persistente para anexos. Flyway executa as
migrações na inicialização; Nginx encaminha HTTP para Spring Boot e
`/socket.io` para o servidor Socket.IO. No dashboard do Render, crie um
Blueprint apontando para a raiz deste repositório e informe:

- `CORS_ORIGINS`: URL exata do frontend publicado (e outras origens necessárias), separadas por vírgula.
- `BASE_URL`: URL pública `https://...onrender.com` do backend.
- `EVOLUTION_API_URL`, `EVOLUTION_API_KEY` e `EVOLUTION_INSTANCE`: instância Evolution API acessível pela internet. O `localhost:8080` local não funciona no Render.

O serviço e o disco persistente exigem plano compatível com o Render. O
PostgreSQL da Evolution API é independente do PostgreSQL do chatZ.

Depois que o backend estiver publicado, configure no projeto Vercel do frontend:

```env
VITE_API_URL=https://SUA-API.onrender.com
VITE_SOCKET_URL=https://SUA-API.onrender.com
```

Salve as variáveis e faça um novo deploy do frontend. Verifique `GET
https://SUA-API.onrender.com/` (deve responder `status: "ok"`), login, anexos e
conexão Socket.IO.

### Banco PostgreSQL e migração de dados

O schema PostgreSQL inicial está versionado em
`backend-java/src/main/resources/db/migration/`. O backend Java usa o schema e
os dados PostgreSQL existentes.

Para validar o backend Java e o frontend:

```powershell
cd backend-java
mvn clean verify
cd ..\frontend
npm run build
npm run lint
```

## Autenticação

O login usa JWT. As senhas são armazenadas com BCrypt e o mesmo token autentica
chamadas HTTP e conexões Socket.IO.

## Autor

Marcelino Souza — [GitHub](https://github.com/marcellino-dev) · [LinkedIn](https://linkedin.com/in/marcelino-dev)
