package com.iedev.flowmanager.application.port.in;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Сценарий скачивания результата конвертации.
 */
public interface DownloadConversionResultUseCase {

    /**
     * Скачивает результат конвертации в указанный файл.
     *
     * @param fileId идентификатор задачи конвертации
     * @param destination путь к файлу, в который необходимо сохранить результат
     * @return исходное имя результирующего файла
     */
    String download(UUID fileId, Path destination);
}