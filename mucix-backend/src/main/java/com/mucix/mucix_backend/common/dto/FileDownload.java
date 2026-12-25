package com.mucix.mucix_backend.common.dto;

import org.springframework.core.io.Resource;

/**
 * A stored file ready to stream to the client.
 */
public record FileDownload(Resource resource, String fileName, String contentType) {
}
