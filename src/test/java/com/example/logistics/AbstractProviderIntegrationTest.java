package com.example.logistics;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Shared setup + HTTP helpers for per-provider RPC integration tests. Subclass and write
 * assertions specific to your provider — see {@link UspsProviderIntegrationTest} and
 * {@link LogisticsRpcIntegrationTest} for examples.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractProviderIntegrationTest {

    @Autowired
    protected TestRestTemplate rest;

    protected <T> ResponseEntity<T> post(String url, Object body, Class<T> responseType) {
        return rest.postForEntity(url, body, responseType);
    }

    protected <T> ResponseEntity<T> exchange(String url, Object body,
                                             ParameterizedTypeReference<T> typeRef) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), typeRef);
    }
}
