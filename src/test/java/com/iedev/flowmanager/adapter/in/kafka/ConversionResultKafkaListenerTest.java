package com.iedev.flowmanager.adapter.in.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.application.port.in.ProcessConversionResultUseCase;
import com.iedev.flowmanager.application.event.ConversionResultEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversionResultKafkaListenerTest {

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private ProcessConversionResultUseCase processConversionResultUseCase;

    @Mock
    private Acknowledgment acknowledgment;

    private ConversionResultKafkaListener listener;

    @BeforeEach
    void setUp() {
        listener = new ConversionResultKafkaListener(
                objectMapper,
                processConversionResultUseCase
        );
    }

    @Test
    void shouldProcessMessageAndAcknowledge() throws IOException {
        String payload = "{\"eventId\":\"test-event\"}";
        ConversionResultEvent event = mock(ConversionResultEvent.class);

        when(objectMapper.readValue(payload, ConversionResultEvent.class))
                .thenReturn(event);

        listener.listen(payload, acknowledgment);

        verify(processConversionResultUseCase).process(event, payload);
        verify(acknowledgment).acknowledge();
    }

    @Test
    void shouldNotAcknowledgeWhenDeserializationFails() throws IOException {
        String payload = "invalid-json";

        when(objectMapper.readValue(payload, ConversionResultEvent.class))
                .thenThrow(new JsonProcessingException("Invalid JSON") {});

        assertThrows(
                IOException.class,
                () -> listener.listen(payload, acknowledgment)
        );

        verifyNoInteractions(processConversionResultUseCase);
        verifyNoInteractions(acknowledgment);
    }

    @Test
    void shouldNotAcknowledgeWhenProcessingFails() throws IOException {
        String payload = "{\"eventId\":\"test-event\"}";
        ConversionResultEvent event = mock(ConversionResultEvent.class);

        when(objectMapper.readValue(payload, ConversionResultEvent.class))
                .thenReturn(event);

        doThrow(new IllegalStateException("Processing failed"))
                .when(processConversionResultUseCase)
                .process(event, payload);

        assertThrows(
                IllegalStateException.class,
                () -> listener.listen(payload, acknowledgment)
        );

        verify(processConversionResultUseCase).process(event, payload);
        verifyNoInteractions(acknowledgment);
    }
}