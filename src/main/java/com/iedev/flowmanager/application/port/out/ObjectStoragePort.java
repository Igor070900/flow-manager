package com.iedev.flowmanager.application.port.out;

import java.nio.file.Path;

/**
 * Output port for managing objects in external storage.
 */
public interface ObjectStoragePort {

    /**
     * Uploads a local file to the specified bucket.
     *
     * @param bucket target bucket
     * @param objectKey destination object key
     * @param source local file to upload
     */
    void upload(String bucket, String objectKey, Path source);

    /**
     * Downloads an object to a local file.
     *
     * @param bucket source bucket
     * @param objectKey object key
     * @param destination local destination file
     */
    void download(String bucket, String objectKey, Path destination);

    /**
     * Deletes an object from the specified bucket.
     *
     * @param bucket source bucket
     * @param objectKey object key to delete
     */
    void delete(String bucket, String objectKey);
}
