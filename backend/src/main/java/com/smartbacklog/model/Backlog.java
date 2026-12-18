package com.smartbacklog.model;

import java.util.List;

/** The existing backlog the document is compared against (SDD §4.1). */
public record Backlog(String project, List<BacklogItem> items) {

    public static final Backlog EMPTY = new Backlog("", List.of());
}
