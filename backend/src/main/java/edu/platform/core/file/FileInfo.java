package edu.platform.core.file;

import java.time.LocalDateTime;

/** Public file metadata. Internal storage keys and checksums are never serialized. */
public record FileInfo(long id, String originalName, long fileSize, LocalDateTime createdAt) {}
