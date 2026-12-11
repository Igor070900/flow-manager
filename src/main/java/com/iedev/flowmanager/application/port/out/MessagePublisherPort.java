package com.iedev.flowmanager.application.port.out;

import java.util.concurrent.CompletableFuture;

/**
 * Publishes a message to a messaging destination.
 */
public interface MessagePublisherPort {

    /**
     * Publishes a message asynchronously.
     *
     * @param topic the destination topic
     * @param payload the message payload
     * @return a future completed when the broker acknowledges the message
     */
    CompletableFuture<Void> publish(String topic, String payload);
}