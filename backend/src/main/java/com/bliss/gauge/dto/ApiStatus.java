package com.bliss.gauge.dto;

public record ApiStatus(boolean available, String message, String workbookName, Long lastModified) {
}
