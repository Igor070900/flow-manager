package com.iedev.flowmanager.adapter.out.storage;

import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.nio.file.Path;

/**
 * S3-compatible object storage adapter.
 *
 * <p>Provides file upload, download and deletion operations using AWS SDK
 * and an S3-compatible storage service such as RustFS.</p>
 */
@Component
@RequiredArgsConstructor
public class S3StorageAdapter implements ObjectStoragePort {
    private final S3Client s3Client;

    @Override
    public void upload(String bucket, String objectKey, Path source) {
        var request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        s3Client.putObject(request, RequestBody.fromFile(source));
    }

    @Override
    public void download(String bucket, String objectKey, Path destination) {
        var request = GetObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        s3Client.getObject(request, destination);
    }

    @Override
    public void delete(String bucket, String objectKey) {
        var request = DeleteObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .build();
        s3Client.deleteObject(request);
    }
}
