package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.domain.model.ConversionTask;

/**
 * Output port for persisting conversion tasks.
 */
public interface ConversionTaskRepositoryPort {

    /**
     * Saves a conversion task.
     *
     * @param task conversion task to save
     */
    void save(ConversionTask task);
}