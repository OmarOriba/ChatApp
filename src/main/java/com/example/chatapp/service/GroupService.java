package com.example.chatapp.service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/** In-memory group membership used by WebSocket routing and reconnect sync. */
@Service
public class GroupService {

    private final ConcurrentHashMap<String, Set<String>> membersByGroup = new ConcurrentHashMap<>();

    public boolean join(String groupName, String username) {
        String group = normalizeGroupName(groupName);
        if (group == null || username == null || username.isBlank()) {
            return false;
        }
        membersByGroup.computeIfAbsent(group, ignored -> ConcurrentHashMap.newKeySet()).add(username);
        return true;
    }

    public boolean leave(String groupName, String username) {
        String group = normalizeGroupName(groupName);
        if (group == null || username == null) return false;
        Set<String> members = membersByGroup.get(group);
        if (members == null || !members.remove(username)) return false;
        if (members.isEmpty()) membersByGroup.remove(group, members);
        return true;
    }

    public Set<String> membersOf(String groupAddress) {
        String group = normalizeGroupName(groupAddress);
        if (group == null) {
            return Set.of();
        }
        Set<String> members = membersByGroup.get(group);
        return members == null ? Set.of() : Set.copyOf(members);
    }

    public Set<String> groupsFor(String username) {
        if (username == null) {
            return Set.of();
        }
        Set<String> groups = ConcurrentHashMap.newKeySet();
        membersByGroup.forEach((group, members) -> {
            if (members.contains(username)) {
                groups.add(group);
            }
        });
        return Set.copyOf(groups);
    }

    public boolean isMember(String groupName, String username) {
        String group = normalizeGroupName(groupName);
        return group != null && membersByGroup.getOrDefault(group, Set.of()).contains(username);
    }

    public static String normalizeGroupName(String value) {
        if (value == null) {
            return null;
        }
        String group = value.startsWith("group:") ? value.substring("group:".length()) : value;
        group = group.trim();
        return group.isEmpty() ? null : group;
    }
}
