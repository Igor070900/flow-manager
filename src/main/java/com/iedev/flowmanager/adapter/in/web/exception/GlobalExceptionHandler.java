package com.iedev.flowmanager.adapter.in.web.exception;

import com.iedev.flowmanager.domain.exception.ConversionResultNotAvailableException;
import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Обрабатывает исключения REST API и преобразует их в HTTP-ответы.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Обрабатывает ситуацию, когда задача конвертации не найдена.
     * Возникает при некорректной загрузке файла, например пустой загружаемый файл.
     *
     * @param exception исключение, возникшее при поиске задачи
     * @return HTTP-ответ со статусом 404 Not Found
     */
    @ExceptionHandler(InvalidFileException.class)
    public ResponseEntity<Void> handleInvalidFile(InvalidFileException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
    }

    /**
     * Обрабатывает ситуацию, когда задача конвертации не найдена.
     *
     * @param exception исключение отсутствующей задачи
     * @return HTTP 404 Not Found
     */
    @ExceptionHandler(ConversionTaskNotFoundException.class)
    public ResponseEntity<Void> handleConversionTaskNotFound(ConversionTaskNotFoundException exception) {
        return ResponseEntity.notFound().build();
    }

    /**
     * Обрабатывает попытку скачать результат, который ещё недоступен.
     *
     * @param exception исключение, возникшее при проверке доступности результата
     * @return HTTP-ответ со статусом 409 Conflict
     */
    @ExceptionHandler(ConversionResultNotAvailableException.class)
    public ResponseEntity<Void> handleConversionResultNotAvailable(ConversionResultNotAvailableException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}