package com.smartbacklog.model;

import java.util.List;

/** One existing backlog item; {@code type}, {@code priority} and {@code status} are free text, not enforced. */
public record BacklogItem(
        String id,
        String title,
        String description,
        String type,
        String priority,
        String status,
        List<String> labels) {}
