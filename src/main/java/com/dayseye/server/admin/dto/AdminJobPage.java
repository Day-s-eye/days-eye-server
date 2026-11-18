package com.dayseye.server.admin.dto;

import java.util.List;

public record AdminJobPage(List<AdminJob> items, int page, int size, long totalCount) {
}
