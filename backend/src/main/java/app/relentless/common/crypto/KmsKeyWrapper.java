package app.relentless.common.crypto;

import com.google.cloud.kms.v1.DecryptRequest;
import com.google.cloud.kms.v1.EncryptRequest;
import com.google.cloud.kms.v1.KeyManagementServiceClient;
import com.google.protobuf.ByteString;

/**
 * Wraps data keys with a symmetric key in Cloud KMS. The KMS key never leaves Google's key
 * service: this sends it a data key and gets the wrapped form back, and the reverse.
 *
 * <p>KMS rotates the key every 90 days. A wrapped key records which version wrapped it, so older
 * ones still unwrap.
 */
final class KmsKeyWrapper implements KeyWrapper, AutoCloseable {

    private final KeyManagementServiceClient kms;
    private final String keyName;

    /** @param keyName {@code projects/…/locations/…/keyRings/…/cryptoKeys/…} */
    KmsKeyWrapper(KeyManagementServiceClient kms, String keyName) {
        this.kms = kms;
        this.keyName = keyName;
    }

    @Override
    public byte[] wrap(byte[] dataKey, byte[] context) {
        EncryptRequest request = EncryptRequest.newBuilder()
                .setName(keyName)
                .setPlaintext(ByteString.copyFrom(dataKey))
                .setAdditionalAuthenticatedData(ByteString.copyFrom(context))
                .build();
        return kms.encrypt(request).getCiphertext().toByteArray();
    }

    @Override
    public byte[] unwrap(byte[] wrappedKey, byte[] context) {
        DecryptRequest request = DecryptRequest.newBuilder()
                .setName(keyName)
                .setCiphertext(ByteString.copyFrom(wrappedKey))
                .setAdditionalAuthenticatedData(ByteString.copyFrom(context))
                .build();
        return kms.decrypt(request).getPlaintext().toByteArray();
    }

    @Override
    public String id() {
        return keyName;
    }

    /** Called by Spring at shutdown. */
    @Override
    public void close() {
        kms.close();
    }
}
