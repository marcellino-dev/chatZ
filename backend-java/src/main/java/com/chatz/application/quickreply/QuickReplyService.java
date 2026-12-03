package com.chatz.application.quickreply;

import com.chatz.application.ApplicationException;
import com.chatz.domain.quickreply.QuickReply;
import com.chatz.domain.quickreply.QuickReplyRepository;
import com.chatz.domain.quickreply.QuickReplyRepository.Changes;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class QuickReplyService {
    private final QuickReplyRepository replies;

    public QuickReplyService(QuickReplyRepository replies) {
        this.replies = replies;
    }

    public List<QuickReply> list() {
        return replies.findAll();
    }

    public QuickReply create(String title, String content, String category) {
        validateTitle(title);
        validateContent(content);
        validateCategory(category);
        return replies.create(title.trim(), content.trim(), category == null ? null : category.trim());
    }

    public QuickReply update(String id, Changes changes) {
        if (!changes.titleProvided() && !changes.contentProvided() && !changes.categoryProvided()) {
            throw new ApplicationException("Informe ao menos um campo para atualizar", 400);
        }
        if (replies.findById(id).isEmpty()) {
            throw new ApplicationException("Resposta pronta não encontrada", 404);
        }
        String title = changes.title();
        String content = changes.content();
        String category = changes.category();
        if (changes.titleProvided()) {
            validateTitle(title);
            title = title.trim();
        }
        if (changes.contentProvided()) {
            validateContent(content);
            content = content.trim();
        }
        if (changes.categoryProvided()) {
            validateCategory(category);
            category = category == null ? null : category.trim();
        }
        return replies.update(id, new Changes(changes.titleProvided(), title, changes.contentProvided(),
                content, changes.categoryProvided(), category));
    }

    public void delete(String id) {
        if (replies.findById(id).isEmpty()) {
            throw new ApplicationException("Resposta pronta não encontrada", 404);
        }
        replies.delete(id);
    }

    private void validateTitle(String title) {
        if (title == null || title.trim().length() < 2 || title.trim().length() > 80) {
            throw new ApplicationException("Título muito curto", 400);
        }
    }

    private void validateContent(String content) {
        if (content == null || content.trim().isEmpty() || content.trim().length() > 4000) {
            throw new ApplicationException("Mensagem obrigatória", 400);
        }
    }

    private void validateCategory(String category) {
        if (category != null && (category.trim().isEmpty() || category.trim().length() > 40)) {
            throw new ApplicationException("Dados inválidos", 400);
        }
    }
}
