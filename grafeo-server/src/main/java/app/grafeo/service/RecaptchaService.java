package app.grafeo.service;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Server-side verification of Google reCAPTCHA v2 response tokens using the
 * same site key embedded by the frontend signup/demo forms.
 */
@Service
public class RecaptchaService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RecaptchaService.class);

    private static final String DEFAULT_VERIFY_URL = "https://www.google.com/recaptcha/api/siteverify";
    private static final long DEFAULT_TIMEOUT_SECONDS = 5;

    public enum VerificationResult {
        SUCCESS,
        INVALID_TOKEN,
        PROVIDER_ERROR
    }

    private final OkHttpClient httpClient;
    private final String secret;
    private final String verifyUrl;

    @Autowired
    public RecaptchaService(
            @Value("${recaptcha.secret:}") String secret,
            @Value("${recaptcha.verifyUrl:" + DEFAULT_VERIFY_URL + "}") String verifyUrl) {
        this(secret, verifyUrl, defaultHttpClient());
    }

    RecaptchaService(String secret, String verifyUrl, OkHttpClient httpClient) {
        this.secret = secret;
        this.verifyUrl = verifyUrl;
        this.httpClient = httpClient;
    }

    private static OkHttpClient defaultHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build();
    }

    /**
     * Verifies a reCAPTCHA response token with Google's siteverify endpoint.
     *
     * @return SUCCESS when Google confirms the token, INVALID_TOKEN when Google
     * rejects it, and PROVIDER_ERROR when verification could not be completed
     * (missing configuration, network/HTTP failure or malformed response).
     */
    public VerificationResult verify(String token) {
        if (token == null || token.isBlank()) {
            return VerificationResult.INVALID_TOKEN;
        }
        if (secret == null || secret.isBlank()) {
            LOGGER.error("reCAPTCHA secret is not configured; cannot verify demo sign-in");
            return VerificationResult.PROVIDER_ERROR;
        }

        FormBody formBody = new FormBody.Builder()
                .add("secret", secret)
                .add("response", token)
                .build();
        Request request = new Request.Builder()
                .url(verifyUrl)
                .post(formBody)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                LOGGER.warn("reCAPTCHA siteverify returned HTTP {}", response.code());
                return VerificationResult.PROVIDER_ERROR;
            }
            if (response.body() == null) {
                LOGGER.warn("reCAPTCHA siteverify returned an empty response body");
                return VerificationResult.PROVIDER_ERROR;
            }

            String body = response.body().string();
            JSONObject json = new JSONObject(body);
            if (!json.has("success")) {
                LOGGER.warn("reCAPTCHA siteverify response is missing the success field");
                return VerificationResult.PROVIDER_ERROR;
            }
            if (json.optBoolean("success", false)) {
                return VerificationResult.SUCCESS;
            }

            LOGGER.info("reCAPTCHA verification failed, error-codes: {}", json.opt("error-codes"));
            return VerificationResult.INVALID_TOKEN;
        } catch (IOException e) {
            LOGGER.warn("Unable to verify reCAPTCHA token: {}", e.getMessage());
            return VerificationResult.PROVIDER_ERROR;
        } catch (JSONException e) {
            LOGGER.warn("Invalid JSON in reCAPTCHA siteverify response");
            return VerificationResult.PROVIDER_ERROR;
        }
    }
}
