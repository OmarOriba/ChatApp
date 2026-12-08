package com.example.chatapp;

import com.example.chatapp.model.Message;
import com.example.chatapp.repository.UserAccountRepository;
import com.example.chatapp.service.MessageService;
import com.example.chatapp.service.RegistrationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabasePersistenceTests {

    @TempDir
    Path tempDir;

    @Test
    void usersMessagesAndSequenceSurviveApplicationRestart() {
        String username = "restart_user";
        String messageId = "restart-message-1";
        long originalSequence;
        String jdbcUrl = "jdbc:h2:file:" + tempDir.resolve("chatapp").toAbsolutePath()
                .toString().replace('\\', '/');

        try (ConfigurableApplicationContext firstRun = startApp(jdbcUrl)) {
            firstRun.getBean(RegistrationService.class).register(username, "restart-password-123");

            Message message = new Message();
            message.setId(messageId);
            message.setFrom(username);
            message.setTo("friend");
            message.setText("saved before restart");
            message.setTime(System.currentTimeMillis());
            originalSequence = firstRun.getBean(MessageService.class).save(message).getSeq();
        }

        try (ConfigurableApplicationContext secondRun = startApp(jdbcUrl)) {
            assertTrue(secondRun.getBean(UserAccountRepository.class).existsByUsername(username));
            Message restored = secondRun.getBean(MessageService.class)
                    .findAfter("friend", originalSequence - 1)
                    .stream()
                    .filter(message -> messageId.equals(message.getId()))
                    .findFirst()
                    .orElseThrow();

            assertEquals("saved before restart", restored.getText());
            assertEquals(originalSequence, restored.getSeq());
        }
    }

    private ConfigurableApplicationContext startApp(String jdbcUrl) {
        return new SpringApplicationBuilder(ChatappApplication.class)
                .web(WebApplicationType.NONE)
                .properties("spring.main.banner-mode=off")
                .run("--spring.datasource.url=" + jdbcUrl,
                        "--spring.jpa.hibernate.ddl-auto=update",
                        "--spring.main.web-application-type=none");
    }
}
