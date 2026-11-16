import express from 'express';
import cors from 'cors';
import authRoutes from './modules/auth/auth.routes';
import ticketRoutes from './modules/tickets/ticket.routes';
import sectorRoutes from './modules/sectors/sector.routes';
import botRoutes from './modules/bot/bot.routes';
import whatsappRoutes from './modules/whatsapp/whatsapp.routes';
import uploadRoutes from './modules/uploads/upload.routes';
import contactRoutes from './modules/contacts/contact.routes';
import quickReplyRoutes from './modules/quickReplies/quickReply.routes';
import stickerRoutes from './modules/stickers/sticker.routes';
import tagRoutes from './modules/tags/tag.routes';
import followUpRoutes from './modules/followUps/followUp.routes';
import performanceRoutes from './modules/performance/performance.routes';
import { errorHandler } from './middlewares/errorHandler';
import { uploadsDir } from './modules/uploads/upload.service';
import { env } from './config/env';

const app = express();

app.use(cors({ origin: env.CORS_ORIGINS, credentials: true }));
app.use(express.json());

// Servir arquivos enviados em /uploads/*
app.use('/uploads', express.static(uploadsDir));

// Health check
app.get('/', (req, res) => {
  res.json({
    app: 'chatZ',
    status: 'ok',
    message: 'chatZ rodando 🚀',
    version: '0.1.0',
  });
});

// Rotas
app.use('/auth', authRoutes);
app.use('/tickets', ticketRoutes);
app.use('/sectors', sectorRoutes);
app.use('/contacts', contactRoutes);
app.use('/quick-replies', quickReplyRoutes);
app.use('/stickers', stickerRoutes);
app.use('/tags', tagRoutes);
app.use('/follow-ups', followUpRoutes);
app.use('/performance', performanceRoutes);
app.use('/bot', botRoutes);
app.use('/whatsapp', whatsappRoutes);
app.use('/uploads', uploadRoutes);

// Error handler
app.use(errorHandler);

export default app;