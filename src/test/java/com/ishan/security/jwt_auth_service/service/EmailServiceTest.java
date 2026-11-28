package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;

import com.ishan.security.jwt_auth_service.exception.EmailSendingException;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

class EmailServiceTest {
    @Test
    void smtpFailureIsWrappedForBothEmailFlows() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        SpringTemplateEngine stringTemplates = new SpringTemplateEngine();
        stringTemplates.setTemplateResolver(new org.thymeleaf.templateresolver.StringTemplateResolver());
        doThrow(new MailSendException("private SMTP details")).when(sender).send(any(MimeMessage.class));
        EmailService service = new EmailService(sender, stringTemplates);

        assertThatThrownBy(() -> service.sendVerificationEmail("user@example.com", "User", "https://example.com/verify"))
                .isInstanceOf(EmailSendingException.class).hasMessage("Failed to send verification email");
        assertThatThrownBy(() -> service.sendPasswordResetEmail("user@example.com", "User", "https://example.com/reset"))
                .isInstanceOf(EmailSendingException.class).hasMessage("Failed to send password reset email");
    }
}
