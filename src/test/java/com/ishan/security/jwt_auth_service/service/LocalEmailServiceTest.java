package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

    @Test
    void neonProfilePrintsLinksWithoutUsingSmtp(@TempDir Path tempDir) {
        contextRunner
                .withPropertyValues("spring.profiles.active=neon",
                        "app.local-email.file=" + tempDir.resolve("local-emails.log"))
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailService.class);
                    EmailService service = context.getBean(EmailService.class);
                    assertThat(service).isExactlyInstanceOf(LocalEmailService.class);
                    service.sendPasswordResetEmail("local@example.com", "Local User",
                            "http://localhost:3000/reset?token=local");
                    verifyNoInteractions(sender, templates);
                });
    }

    @Test
    void localLinksAreAppendedToTheLinkFile(@TempDir Path tempDir) {
        Path linkFile = tempDir.resolve("local-emails.log");
        contextRunner
                .withPropertyValues("spring.profiles.active=neon", "app.local-email.file=" + linkFile)
                .run(context -> {
                    EmailService service = context.getBean(EmailService.class);
                    service.sendPasswordResetEmail("local@example.com", "Local User",
                            "http://localhost:8080/reset-password?token=def");

                    assertThat(Files.readAllLines(linkFile)).containsExactly(
                            "reset password for local@example.com: http://localhost:8080/reset-password?token=def");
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
