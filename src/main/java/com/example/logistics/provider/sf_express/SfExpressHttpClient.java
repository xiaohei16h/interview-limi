
package com.example.logistics.provider.sf_express;

import com.example.logistics.exception.LogisticsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

@Component
@ConditionalOnProperty(
        name = "logistics.sf_express.client",
        havingValue = "http",
        matchIfMissing = true)
public class SfExpressHttpClient implements SfExpressClient {

    private static final Logger log = LoggerFactory.getLogger(SfExpressHttpClient.class);

    // Bounded so a hung carrier API cannot block the RPC thread indefinitely.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
    private static final String API_KEY_HEADER = "X-SF-Api-Key";

    private final RestClient restClient;

    public SfExpressHttpClient(
            @Value("${logistics.sf_express.base-url:https://api.sf_express.example.local}") String baseUrl) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        rf.setReadTimeout((int) READ_TIMEOUT.toMillis());
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(rf)
                .build();
        log.info("SfExpressHttpClient initialised baseUrl={} connect={}ms read={}ms",
                baseUrl, CONNECT_TIMEOUT.toMillis(), READ_TIMEOUT.toMillis());
    }

    @Override
    public String createShipment(String apiKey) {
        Map<String, Object> response = invoke(() -> restClient.post()
                .uri("/shipments")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, resp) -> {
                    throw new LogisticsException(
                            "createShipment rejected: HTTP " + resp.getStatusCode().value());
                })
                .body(new ParameterizedTypeReference<Map<String, Object>>() {}),
                "createShipment");
        if (response == null || !(response.get("trackingNumber") instanceof String tn) || tn.isBlank()) {
            throw new LogisticsException("createShipment returned no trackingNumber");
        }
        return tn;
    }

    @Override
    public String fetchLabel(String apiKey, String trackingNumber) {
        Map<String, Object> response = invoke(() -> restClient.get()
                .uri("/shipments/{tn}/label", trackingNumber)
                .header(API_KEY_HEADER, apiKey)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, resp) -> {
                    throw new LogisticsException(
                            "fetchLabel rejected for " + trackingNumber
                                    + ": HTTP " + resp.getStatusCode().value());
                })
                .body(new ParameterizedTypeReference<Map<String, Object>>() {}),
                "fetchLabel");
        if (response == null || !(response.get("labelUrl") instanceof String url) || url.isBlank()) {
            throw new LogisticsException("fetchLabel returned no labelUrl");
        }
        return url;
    }

    @Override
    public Optional<SfExpressRate> quoteRate(String apiKey, double weightGram, String targetCountry) {
        try {
            Map<String, Object> response = restClient.post()
                    .uri("/rates")
                    .header(API_KEY_HEADER, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "weightGram", weightGram,
                            "targetCountry", targetCountry))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
            if (response == null || !(response.get("fee") instanceof Number fee)) {
                return Optional.empty();
            }
            String currency = response.get("currency") instanceof String c ? c : "USD";
            return Optional.of(new SfExpressRate(BigDecimal.valueOf(fee.doubleValue()), currency));
        } catch (Exception e) {
            log.debug("quoteRate failed (weight={} country={}): {}",
                    weightGram, targetCountry, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Wraps an HTTP call so every transport/server failure surfaces as
     * {@link LogisticsException} with the operation name in the message.
     */
    private <T> T invoke(java.util.function.Supplier<T> call, String operation) {
        try {
            return call.get();
        } catch (LogisticsException e) {
            throw e;
        } catch (RestClientResponseException e) {
            throw new LogisticsException(operation + " failed: HTTP " + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new LogisticsException(operation + " unreachable: " + e.getMessage());
        } catch (RestClientException e) {
            throw new LogisticsException(operation + " failed: " + e.getMessage());
        }
    }
}
