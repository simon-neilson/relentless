package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.api.gax.core.NoCredentialsProvider;
import com.google.api.gax.grpc.GrpcTransportChannel;
import com.google.api.gax.rpc.ApiException;
import com.google.api.gax.rpc.FixedTransportChannelProvider;
import com.google.cloud.kms.v1.DecryptRequest;
import com.google.cloud.kms.v1.DecryptResponse;
import com.google.cloud.kms.v1.EncryptRequest;
import com.google.cloud.kms.v1.EncryptResponse;
import com.google.cloud.kms.v1.KeyManagementServiceClient;
import com.google.cloud.kms.v1.KeyManagementServiceGrpc;
import com.google.cloud.kms.v1.KeyManagementServiceSettings;
import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link KmsKeyWrapper} through the real Cloud KMS client, talking to a stand-in KMS inside this
 * process. It checks what the wrapper sends and how it reads the answers; it can't check Google's
 * side, which the production start-up check does ({@code EncryptionConfig.fieldEncryptionCheck}).
 */
class KmsKeyWrapperTest {

    private static final String KEY =
            "projects/test/locations/australia-southeast1/keyRings/relentless/cryptoKeys/field-encryption";
    private static final byte[] ALICE = "alice".getBytes(StandardCharsets.UTF_8);
    private static final byte[] BOB = "bob".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DATA_KEY = countingBytes(32);

    private final FakeKms kms = new FakeKms();
    private Server server;
    private ManagedChannel channel;
    private KmsKeyWrapper wrapper;

    @BeforeEach
    void startKms() throws IOException {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(kms)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        KeyManagementServiceSettings settings = KeyManagementServiceSettings.newBuilder()
                .setCredentialsProvider(NoCredentialsProvider.create())
                .setTransportChannelProvider(FixedTransportChannelProvider.create(GrpcTransportChannel.create(channel)))
                .build();
        wrapper = new KmsKeyWrapper(KeyManagementServiceClient.create(settings), KEY);
    }

    @AfterEach
    void stopKms() {
        wrapper.close();
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void wrapsAndUnwrapsWithTheNamedKey() {
        byte[] wrapped = wrapper.wrap(DATA_KEY, ALICE);

        assertThat(wrapped).isNotEqualTo(DATA_KEY);
        assertThat(wrapper.unwrap(wrapped, ALICE)).isEqualTo(DATA_KEY);
        assertThat(kms.keysAskedFor).containsExactly(KEY, KEY);
        assertThat(wrapper.id()).isEqualTo(KEY);
    }

    @Test
    void sendsTheContextSoAKeyOnlyUnwrapsForItsUser() {
        byte[] wrapped = wrapper.wrap(DATA_KEY, ALICE);

        assertThatThrownBy(() -> wrapper.unwrap(wrapped, BOB)).isInstanceOf(ApiException.class);
    }

    /** 0, 1, 2, …: stands in for a data key without looking like a secret to the secret scan. */
    private static byte[] countingBytes(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    /**
     * Not real encryption: "wraps" by putting the context in front of the reversed key, and
     * refuses to unwrap under a different context, as Cloud KMS does.
     */
    private static final class FakeKms extends KeyManagementServiceGrpc.KeyManagementServiceImplBase {

        final List<String> keysAskedFor = new ArrayList<>();

        @Override
        public void encrypt(EncryptRequest request, StreamObserver<EncryptResponse> response) {
            keysAskedFor.add(request.getName());
            response.onNext(EncryptResponse.newBuilder()
                    .setName(request.getName() + "/cryptoKeyVersions/1")
                    .setCiphertext(request.getAdditionalAuthenticatedData().concat(reversed(request.getPlaintext())))
                    .build());
            response.onCompleted();
        }

        @Override
        public void decrypt(DecryptRequest request, StreamObserver<DecryptResponse> response) {
            keysAskedFor.add(request.getName());
            ByteString context = request.getAdditionalAuthenticatedData();
            if (!request.getCiphertext().startsWith(context)) {
                response.onError(Status.INVALID_ARGUMENT
                        .withDescription("Decryption failed: the ciphertext is invalid.")
                        .asRuntimeException());
                return;
            }
            response.onNext(DecryptResponse.newBuilder()
                    .setPlaintext(reversed(request.getCiphertext().substring(context.size())))
                    .build());
            response.onCompleted();
        }

        private static ByteString reversed(ByteString bytes) {
            byte[] copy = bytes.toByteArray();
            for (int i = 0, j = copy.length - 1; i < j; i++, j--) {
                byte swap = copy[i];
                copy[i] = copy[j];
                copy[j] = swap;
            }
            return ByteString.copyFrom(copy);
        }
    }
}
