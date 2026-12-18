package com.smartbacklog.model;

import java.util.List;

public record InjectionCheck(boolean suspected, List<String> phrases, boolean reportedByModel) {}
