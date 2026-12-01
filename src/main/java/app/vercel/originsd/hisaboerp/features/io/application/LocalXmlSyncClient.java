package app.vercel.originsd.hisaboerp.features.io.application;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Offline HTTP client for pulling/pushing XML envelopes with a local XML server on http://localhost:9000.
 */
public final class LocalXmlSyncClient {

    private static final String DEFAULT_ENDPOINT = "http://localhost:9000";
    private final HttpClient httpClient;

    public LocalXmlSyncClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public String sendXmlEnvelope(String xmlPayload) {
        return sendXmlEnvelope(DEFAULT_ENDPOINT, xmlPayload);
    }

    public String sendXmlEnvelope(String endpointUrl, String xmlPayload) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpointUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/xml; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(xmlPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("Local XML server returned HTTP " + response.statusCode());
            }
            return response.body();
        } catch (Exception e) {
            throw new IllegalStateException("Could not connect to local XML server at " + endpointUrl
                    + ". Ensure port 9000 is enabled and running locally.", e);
        }
    }
}
