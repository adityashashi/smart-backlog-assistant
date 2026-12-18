package com.smartbacklog.api;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

/**
 * Multipart limits derived from {@code app.limits} (SDD §4.4), so raising one env var moves both checks. A bean, not
 * {@code spring.servlet.multipart.*} placeholders, because the request limit is a sum and placeholders cannot add.
 */
@Configuration
class UploadLimitsConfig {

    // Room for part headers and the form fields that travel with the two files.
    private static final long FORM_OVERHEAD_BYTES = DataSize.ofMegabytes(1).toBytes();

    @Bean
    MultipartConfigElement multipartConfigElement(
            @Value("${app.limits.max-file-bytes}") DataSize document,
            @Value("${app.limits.max-backlog-bytes}") DataSize backlog) {
        long perFile = Math.max(document.toBytes(), backlog.toBytes());
        long perRequest = document.toBytes() + backlog.toBytes() + FORM_OVERHEAD_BYTES;
        return new MultipartConfigElement("", perFile, perRequest, 0);
    }
}
