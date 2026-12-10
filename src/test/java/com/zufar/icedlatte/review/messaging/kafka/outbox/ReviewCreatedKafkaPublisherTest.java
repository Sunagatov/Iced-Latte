package com.zufar.icedlatte.review.messaging.kafka.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zufar.icedlatte.common.monitoring.SentryHandledExceptionReporter;
import com.zufar.icedlatte.common.monitoring.SentryJobMonitor;
import com.zufar.icedlatte.review.messaging.kafka.config.KafkaIntegrationProperties;

class ReviewCreatedKafkaPublisherTest {
    @Test
    void interruptedSendPreservesShutdownSignalAndStopsRemainingBatch() {
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        var repository = mock(OutboxEventRepository.class);
        var properties = new KafkaIntegrationProperties(true, null, null, null, null);
        var first = new OutboxEventRepository.OutboxEventRow(
                UUID.randomUUID(), UUID.randomUUID(), "reviews", "key", "{}", null, 0, 10);
        var second = new OutboxEventRepository.OutboxEventRow(
                UUID.randomUUID(), UUID.randomUUID(), "reviews", "key", "{}", null, 0, 10);
        when(repository.claimPublishableEvents(anyInt(), anyString())).thenReturn(List.of(first, second));
        var publisher = new ReviewCreatedKafkaPublisher(
                kafka,
                new ObjectMapper(),
                properties,
                repository,
                mock(SentryJobMonitor.class),
                mock(SentryHandledExceptionReporter.class));
        try {
            when(kafka.send(any(ProducerRecord.class))).thenAnswer(_ -> {
                Thread.currentThread().interrupt();
                return new CompletableFuture<SendResult<String, String>>();
            });
            publisher.publishPendingOutboxEventsInternal();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verify(kafka, times(1)).send(any(ProducerRecord.class));
            verify(repository).markFailed(eq(first.id()), anyString(), eq(0), eq(10), isA(InterruptedException.class));
            verify(repository, never()).markFailed(eq(second.id()), anyString(), anyInt(), anyInt(), any());
        } finally {
            Thread.interrupted();
        }
    }
}
