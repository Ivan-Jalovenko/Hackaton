package com.ishan.security.jwt_auth_service.service;

import org.springframework.context.annotation.Profile;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;

/** Development delivery: localhost modes print links instead of sending email. */
@Service
@Profile({"local", "neon"})
@Slf4j
public class LocalEmailService extends EmailService {

    public LocalEmailService(JavaMailSender mailSender, TemplateEngine templateEngine) {
        super(mailSender, templateEngine);
    }

    @Override
    public void sendVerificationEmail(@NonNull String to, @NonNull String name, @NonNull String verificationUrl) {
        log.info("LOCAL EMAIL — verify email for {}: {}", to, verificationUrl);
    }

    @Override
    public void sendPasswordResetEmail(@NonNull String to, @NonNull String name, @NonNull String resetUrl) {
        log.info("LOCAL EMAIL — reset password for {}: {}", to, resetUrl);
    }
}
