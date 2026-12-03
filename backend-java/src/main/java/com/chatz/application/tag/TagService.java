package com.chatz.application.tag;

import com.chatz.domain.tag.Tag;
import com.chatz.domain.tag.TagRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TagService {
    private final TagRepository tags;

    public TagService(TagRepository tags) {
        this.tags = tags;
    }

    public List<Tag> list() {
        return tags.findAll();
    }
}
