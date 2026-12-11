package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PersistConversionTaskService {

    private final ConversionTaskRepositoryPort conversionTaskRepositoryPort;
    private final OutboxEventRepositoryPort outboxEventRepositoryPort;

    @Transactional
    public void save(ConversionTask task, OutboxEvent event) {
        conversionTaskRepositoryPort.save(task);
        outboxEventRepositoryPort.save(event);
    }
}