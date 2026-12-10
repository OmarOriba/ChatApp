package com.example.chatapp;

import com.example.chatapp.model.Message;
import com.example.chatapp.model.UserAccount;
import com.example.chatapp.service.MessageService;
import com.example.chatapp.service.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:chatapp-tests;DB_CLOSE_DELAY=-1")
class ChatappApplicationTests {
	@Autowired
	private RegistrationService registrations;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MessageService messages;

	@Test
	void contextLoads() {
	}

	@Test
	void registrationStoresHashedPasswordAndRejectsDuplicateUsername() {
		String username = "test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		String password = "correct-horse-123";

		UserAccount registered = registrations.register(username, password);

		assertEquals(username, registered.getUsername());
		assertNotEquals(password, registered.getPasswordHash());
		assertTrue(passwordEncoder.matches(password, registered.getPasswordHash()));
        assertTrue(registrations.authenticate(username.toUpperCase(), password).isPresent());
        assertTrue(registrations.authenticate(username, "wrong-password").isEmpty());
        assertTrue(registrations.authenticate("unknown_user", password).isEmpty());
		ResponseStatusException duplicate = assertThrows(ResponseStatusException.class,
				() -> registrations.register(username.toUpperCase(), password));
		assertEquals(HttpStatus.CONFLICT, duplicate.getStatusCode());
	}

	@Test
	void messageRetryReturnsStoredMessageAndHistoryCanBeFetchedByUser() {
		String id = UUID.randomUUID().toString();
		Message outgoing = new Message();
		outgoing.setId(id);
		outgoing.setFrom("sender");
		outgoing.setTo("recipient");
		outgoing.setText("hello");
		outgoing.setTime(System.currentTimeMillis());

		Message stored = messages.save(outgoing);
		Message retry = new Message();
		retry.setId(id);
		retry.setFrom("sender");
		retry.setTo("recipient");
		retry.setText("changed retry must not replace stored message");

		Message duplicate = messages.save(retry);

		assertEquals(stored.getSeq(), duplicate.getSeq());
		assertEquals("hello", duplicate.getText());
		assertEquals(1, messages.findAfter("recipient", stored.getSeq() - 1).size());
		assertTrue(messages.findAfter("sender", stored.getSeq() - 1).stream()
				.anyMatch(message -> id.equals(message.getId())));
	}

	@Test
	void directMessageReceiptsAdvanceFromSentToDeliveredToRead() {
		String id = UUID.randomUUID().toString();
		Message outgoing = new Message();
		outgoing.setId(id);
		outgoing.setFrom("receipt_sender");
		outgoing.setTo("receipt_recipient");
		outgoing.setText("receipt check");
		outgoing.setTime(System.currentTimeMillis());

		assertEquals("sent", messages.save(outgoing).getDeliveryStatus());
		assertNull(messages.recordReceipt(id, "someone_else", "delivered"));
		assertEquals("delivered", messages.recordReceipt(id, "receipt_recipient", "delivered").getDeliveryStatus());
		assertEquals("read", messages.recordReceipt(id, "receipt_recipient", "read").getDeliveryStatus());
		assertEquals("read", messages.recordReceipt(id, "receipt_recipient", "delivered").getDeliveryStatus());
	}
}
