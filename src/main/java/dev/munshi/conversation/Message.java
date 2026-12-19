package dev.munshi.conversation;

public record Message(long id, long customerId, String body, int attempts) {
}
