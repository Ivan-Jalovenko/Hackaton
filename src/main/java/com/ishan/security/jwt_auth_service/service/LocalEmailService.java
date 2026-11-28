package com.ishan.security.jwt_auth_service.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;

/**
 * Development delivery: the neon profile prints links instead of sending email.
 * Every link is also appended to {@code app.local-email.file} so it can be opened
 * without scrolling the terminal.
 */
@Service
@Profile("neon")
@Slf4j
public class LocalEmailService extends EmailService {

    private final String linkFile;

    public LocalEmailService(JavaMailSender mailSender, TemplateEngine templateEngine,
            @Value("${app.local-email.file:target/local-emails.log}") String linkFile) {
        super(mailSender, templateEngine);
        this.linkFile = linkFile;
    }

    @Override
    public void sendPasswordResetEmail(@NonNull String to, @NonNull String name, @NonNull String resetUrl) {
        deliver("reset password", to, resetUrl);
    }

    private void deliver(String purpose, String to, String url) {
        log.info("LOCAL EMAIL — {} for {}: {}", purpose, to, url);
        Path path = Path.of(linkFile);
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(path, purpose + " for " + to + ": " + url + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException ex) {
            log.warn("Could not append the local email link to {}: {}", path.toAbsolutePath(), ex.getMessage());
        }
    }
}

