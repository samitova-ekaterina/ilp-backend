package io.github.samitovaekaterina.ilp.storage.s3;

import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import io.github.samitovaekaterina.ilp.storage.service.StoredFileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.exception.SdkServiceException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.ContentStreamProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Keeps files in a storage with the S3 interface: for the hosting platform, whose own disk is emptied. */
public class S3FileStorage implements FileStorage, AutoCloseable {

    private final S3Client client;

    private final S3Settings settings;

    public S3FileStorage(S3Settings settings) {
        this.settings = settings;
        this.client = clientFor(settings);
    }

    @Override
    public String put(FileKind kind, Resource content) {
        FileStorage.requireReadableAgain(content);
        String key = kind.newKey();
        try {
            // Opened anew for every attempt: a repeated request sends the file from its beginning.
            ContentStreamProvider bytes = ContentStreamProvider.fromInputStreamSupplier(() -> opened(content));
            client.putObject(
                    request -> request.bucket(settings.bucket()).key(key),
                    RequestBody.fromContentProvider(
                            bytes, content.contentLength(), MediaType.APPLICATION_OCTET_STREAM_VALUE));
            return key;
        } catch (SdkException e) {
            // The key is named: the storage may have kept the file although its answer was lost.
            throw failure("The file " + key + " could not be stored", e);
        } catch (IOException | UncheckedIOException e) {
            throw new StorageException("The file " + key + " could not be read to be stored", e);
        }
    }

    @Override
    public InputStream open(String key) {
        FileKind.requireKey(key);
        try {
            return client.getObject(request -> request.bucket(settings.bucket()).key(key));
        } catch (NoSuchKeyException e) {
            throw new StoredFileNotFoundException(key);
        } catch (SdkException e) {
            throw failure("The stored file " + key + " could not be opened", e);
        }
    }

    @Override
    public void delete(String key) {
        FileKind.requireKey(key);
        try {
            client.deleteObject(request -> request.bucket(settings.bucket()).key(key));
        } catch (NoSuchKeyException e) {
            // Nothing to do: some storages answer so to a file that is not there, others as if they had deleted it.
        } catch (SdkException e) {
            throw failure("The stored file " + key + " could not be deleted", e);
        }
    }

    @Override
    public void checkAccess() {
        try {
            client.headBucket(request -> request.bucket(settings.bucket())
                    .overrideConfiguration(limits -> limits.apiCallTimeout(settings.checkTimeout())));
        } catch (SdkException e) {
            throw failure("The bucket of the file storage cannot be reached", e);
        }
    }

    /** Closes the connections to the storage. Spring calls it when the application stops. */
    @Override
    public void close() {
        client.close();
    }

    private static S3Client clientFor(S3Settings settings) {
        AwsBasicCredentials keys = AwsBasicCredentials.create(settings.accessKey(), settings.secretKey());
        return S3Client.builder()
                .endpointOverride(URI.create(settings.endpoint()))
                .region(Region.of(settings.region()))
                .credentialsProvider(StaticCredentialsProvider.create(keys))
                // The bucket stands in the path of an address: Neon does not take it in the name of the server.
                .forcePathStyle(true)
                // Storages of other companies do not all know the checksums the library adds by itself.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .overrideConfiguration(limits -> limits.apiCallTimeout(settings.callTimeout()))
                .build();
    }

    private static InputStream opened(Resource content) {
        try {
            return content.getInputStream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Without the exception of the library as the cause: its text may hold the address, and the log prints every cause.
    private static StorageException failure(String what, SdkException e) {
        String why = e instanceof SdkServiceException answer
                ? "the storage answered " + answer.statusCode()
                : "the storage did not answer, "
                        + NestedExceptionUtils.getMostSpecificCause(e)
                                .getClass()
                                .getSimpleName();
        return new StorageException(what + ": " + why);
    }
}
