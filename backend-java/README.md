# chatZ Java backend

Este é o backend-alvo em Java/Spring Boot. O backend Node em `backend/` fica
preservado temporariamente para comparação e rollback; não o remova até concluir
a validação do frontend, banco, Socket.IO e Evolution no seu ambiente.

## Requisitos

- JDK 17 ou superior
- Maven 3.9 ou superior
- PostgreSQL; o schema é gerenciado por Flyway neste módulo

O serviço lê `DATABASE_URL`, `JWT_SECRET`, `JWT_EXPIRES_IN`, `CORS_ORIGINS` e
`PORT` do ambiente ou do `.env` local em `backend-java/`. Use uma URL PostgreSQL
no `.env` Java; o valor
SQLite legado (`file:./dev.db`) não é compatível.
`DATABASE_URL` aceita a URL PostgreSQL usada pelo Prisma (`postgresql://...`)
ou uma URL JDBC (`jdbc:postgresql://...`). O segredo JWT precisa ter pelo menos
16 caracteres e deve ser o mesmo usado pelo backend antigo para manter os
tokens existentes válidos.
O `V1` do Flyway contém o schema PostgreSQL original. Bancos existentes e não
vazios são registrados com baseline na versão 1 sem reaplicar o schema; bancos
novos recebem a migração automaticamente.

```powershell
cd backend-java
$env:JAVA_HOME = "C:\caminho\para\jdk-17"
$env:CHTZ_PORT = "3001"
docker compose up -d
mvn test
mvn spring-boot:run
```

O frontend usa por padrão o proxy Vite para a API Java na porta `3001`, os
uploads no mesmo backend e Socket.IO na porta `3002`. Configure
`VITE_API_URL` e `VITE_SOCKET_URL` apenas quando os serviços estiverem em
outros endereços. `CHTZ_PORT` sobrepõe `PORT` para evitar conflito com a API
Node enquanto ambas estiverem em execução.
O Compose Java reutiliza o volume `backend_chatz_postgres_data` para preservar
o banco atual, e o cria se ainda não existir. Ao trocar o container PostgreSQL
antigo, pare-o sem `-v`; nunca remova o volume se quiser manter os dados.

## Endpoints migrados nesta etapa

- `GET /` — health check
- `POST /auth/login`
- `GET /auth/me`
- `PATCH /auth/me`
- `PUT /auth/me/password`
- `PUT /auth/me/status`
- `PATCH /auth/me/preferences`
- `POST/DELETE /auth/me/profile-picture` — upload JPG/PNG/WEBP com limite de 5 MB
- `GET/POST/PATCH/DELETE /auth/users` — administração de agentes
- `GET/POST/PATCH/DELETE /sectors` — administração de setores
- `GET/POST/PATCH/DELETE /quick-replies`
- `GET /tags`
- `GET /performance/mine`, `/mine/summary`, `/mine/daily` e `/mine/recent`
- `GET/POST/DELETE /stickers`
- `POST /stickers/from-message`
- `GET/POST /follow-ups`
- `GET /follow-ups/mine` e `GET /follow-ups/mine/overdue-count`
- `PATCH /follow-ups/{id}` e `POST /follow-ups/{id}/complete|cancel`
- `GET/POST /contacts`
- `GET/PATCH/DELETE /contacts/{id}`
- `POST/DELETE /contacts/{id}/tags/{tagId}`
- `GET/POST /contacts/from-ticket/{ticketId}`
- `POST /contacts/{id}/start-conversation`
- `GET/POST /tickets`
- `GET /tickets/{id}`
- `GET /tickets/history` — pesquisa e filtros do histórico para atendentes e administradores
- `PATCH /tickets/{id}/assign`
- `PATCH /tickets/{id}/status`
- `PATCH /tickets/{id}/priority`
- `POST /tickets/{id}/transfers` — transferência para atendente ou setor
- `GET /tickets/{id}/transfers` — histórico de transferências
- `GET/POST/DELETE /tickets/{id}/participants`
- `GET/POST/PATCH/DELETE /tickets/{id}/notes`
- `POST /tickets/{id}/tags`
- `DELETE /tickets/{id}/tags/{tagId}`
- `GET /tickets/{ticketId}/messages`
- `POST /tickets/{ticketId}/messages`
- `POST /tickets/{ticketId}/messages/read`
- `POST /uploads` (autenticado) e `GET /uploads/{filename}` (público)
- `GET/POST /whatsapp/webhook` — verificação e recepção `messages.upsert` da Evolution API
- `POST /bot/simulate` (opt-in via `CHTZ_BOT_SIMULATION_ENABLED=true`)
- Socket.IO — autenticação JWT, salas de usuário/setor/ticket, controle de acesso
  às salas, eventos de digitação e publicação de mensagens e atualizações de ticket

As rotas preservam JWT HS256, BCrypt e o schema PostgreSQL existente. Tickets
incluem filtros, autorização, atribuição, participantes, notas, etiquetas e
transferências; mensagens e recibos de leitura são persistidos. O webhook
Evolution processa mensagens de texto e mídia, e o Socket.IO valida JWT e
permissões de salas. O módulo Node `knowledgeBase` não possui arquivos nem
rotas montadas e não é utilizado pelo frontend ou pelo fluxo atual do bot.

Uploads existentes foram copiados para `backend-java/uploads/`, diretório local
ignorado pelo Git. Confirme a cópia e mantenha backup antes de apagar `backend/`;
esse diretório também contém a configuração Docker/PostgreSQL e dados legados.
O teste automatizado não envia mensagens reais ao WhatsApp: faça um teste
controlado no seu aparelho após o cutover.
