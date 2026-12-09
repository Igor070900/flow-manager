package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.domain.model.ConversionTask;

public interface ConversionTaskRepositoryPort {

    void save(ConversionTask task);
}