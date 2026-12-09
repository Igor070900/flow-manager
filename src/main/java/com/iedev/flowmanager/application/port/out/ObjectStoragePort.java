package com.iedev.flowmanager.application.port.out;

import java.nio.file.Path;

public interface ObjectStoragePort {

    void upload(String bucket, String objectKey, Path source);

    void download(String bucket, String objectKey, Path destination);

    void delete(String bucket, String objectKey);
}
