package app.grafeo.service;

import com.sun.net.httpserver.HttpServer;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RecaptchaServiceTest {

    private HttpServer server;
    private String verifyUrl;
    private volatile int responseStatus;
    private volatile String responseBody;
    private final AtomicReference<String> receivedBody = new AtomicReference<>();

    @BeforeEach
    public void setUp() throws IOException {
        responseStatus = 200;
        responseBody = "{\"success\":true}";
        receivedBody.set(null);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/siteverify", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(body);
            }
        });
        server.start();
        verifyUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/siteverify";
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    private RecaptchaService service(String secret) {
        return new RecaptchaService(secret, verifyUrl, new OkHttpClient());
    }

    @Test
    public void validTokenReturnsSuccess() {
        responseStatus = 200;
        responseBody = "{\"success\":true}";

        RecaptchaService.VerificationResult result = service("test-secret").verify("valid-token");

        assertEquals(RecaptchaService.VerificationResult.SUCCESS, result);
        String sentBody = receivedBody.get();
        assertTrue(sentBody.contains("secret=test-secret"));
        assertTrue(sentBody.contains("response=valid-token"));
    }

    @Test
    public void rejectedTokenReturnsInvalidToken() {
        responseStatus = 200;
        responseBody = "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}";

        RecaptchaService.VerificationResult result = service("test-secret").verify("invalid-token");

        assertEquals(RecaptchaService.VerificationResult.INVALID_TOKEN, result);
    }

    @Test
    public void httpFailureReturnsProviderError() {
        responseStatus = 500;
        responseBody = "upstream failure";

        RecaptchaService.VerificationResult result = service("test-secret").verify("valid-token");

        assertEquals(RecaptchaService.VerificationResult.PROVIDER_ERROR, result);
    }

    @Test
    public void malformedResponseReturnsProviderError() {
        responseStatus = 200;
        responseBody = "not-json";

        RecaptchaService.VerificationResult result = service("test-secret").verify("valid-token");

        assertEquals(RecaptchaService.VerificationResult.PROVIDER_ERROR, result);
    }

    @Test
    public void missingSuccessFieldReturnsProviderError() {
        responseStatus = 200;
        responseBody = "{}";

        RecaptchaService.VerificationResult result = service("test-secret").verify("valid-token");

        assertEquals(RecaptchaService.VerificationResult.PROVIDER_ERROR, result);
    }

    @Test
    public void missingSecretReturnsProviderErrorWithoutCallingProvider() {
        RecaptchaService.VerificationResult result = service("").verify("valid-token");

        assertEquals(RecaptchaService.VerificationResult.PROVIDER_ERROR, result);
        assertNull(receivedBody.get());
    }

    @Test
    public void blankTokenReturnsInvalidWithoutCallingProvider() {
        RecaptchaService.VerificationResult result = service("test-secret").verify("  ");

        assertEquals(RecaptchaService.VerificationResult.INVALID_TOKEN, result);
        assertNull(receivedBody.get());
    }
}
