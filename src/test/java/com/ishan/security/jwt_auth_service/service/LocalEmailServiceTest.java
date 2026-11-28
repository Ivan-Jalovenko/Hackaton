package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;

class LocalEmailServiceTest {
    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final TemplateEngine templates = mock(TemplateEngine.class);
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(EmailService.class, LocalEmailService.class)
            .withBean(JavaMailSender.class, () -> sender)
            .withBean(TemplateEngine.class, () -> templates)
            .withPropertyValues("app.security.token.expiry-minutes=15", "spring.application.name=Test");

    @ParameterizedTest
    @ValueSource(strings = {"local", "neon"})
    void developmentProfilePrintsLinksWithoutUsingSmtp(String profile) {
        contextRunner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasSingleBean(EmailService.class);
            EmailService service = context.getBean(EmailService.class);
            assertThat(service).isExactlyInstanceOf(LocalEmailService.class);
            service.sendVerificationEmail("local@example.com", "Local User", "http://localhost:8080/verify?token=local");
            service.sendPasswordResetEmail("local@example.com", "Local User", "http://localhost:3000/reset?token=local");
            verifyNoInteractions(sender, templates);
        });
    }

    @Test
    void defaultProfileKeepsSmtpService() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(EmailService.class);
            assertThat(context.getBean(EmailService.class)).isExactlyInstanceOf(EmailService.class);
            assertThat(context).doesNotHaveBean(LocalEmailService.class);
        });
    }
}
