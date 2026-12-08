package com.example.chatapp.repository;

import com.example.chatapp.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MessageRepository extends JpaRepository<Message, Long> {
    Optional<Message> findById(String id);

    @Query("select m from Message m where m.seq > :seq and (m.from = :user or m.to = :user) order by m.seq asc")
    List<Message> findConversationMessagesAfter(@Param("user") String user, @Param("seq") long seq);
}
