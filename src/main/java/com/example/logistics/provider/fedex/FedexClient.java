package com.example.logistics.provider.fedex;

import com.example.logistics.exception.LogisticsException;

import java.util.Optional;

/**
 * Carrier-API surface for FedEx. Mirrors {@code DhlClient} — production uses
 * {@link FedexHttpClient} (real HTTP via Spring {@code RestClient}); tests/dev use
 * {@link FedexFakeClient} (canned data). {@link FedexProvider} depends only on this
 * interface so the provider layer stays free of HTTP plumbing.
 *
 * <p><b>Error contract.</b>
 * <ul>
 *   <li>{@link #createShipment(String)} and {@link #fetchLabel(String, String)} throw
 *       {@link LogisticsException} for any failure (timeout, 4xx/5xx, malformed payload).
 *       The provider's {@code allocateTrackNumber} / {@code allocateLabel} contracts
 *       surface that as HTTP 409.</li>
 *   <li>{@link #quoteRate(String, double, String)} returns {@link Optional#empty()} for
 *       <i>any</i> failure — the provider's {@code calcShipFee} contract forbids throwing,
 *       so all carrier errors collapse to a {@code NO_RULE_MATCHED} envelope.</li>
 * </ul>
 */
public interface FedexClient {

    /**
     * Create a new shipment at FedEx and return the carrier-assigned tracking number.
     *
     * @param apiKey value of {@code auth_json.apiKey} stored on the channel.
     * @return non-blank tracking number.
     * @throws LogisticsException on any carrier failure.
     */
    String createShipment(String apiKey);

    /**
     * Fetch the printable label URL for an existing tracking number.
     *
     * @return absolute URL to the label asset.
     * @throws LogisticsException on any carrier failure.
     */
    String fetchLabel(String apiKey, String trackingNumber);

    /**
     * Quote a shipping rate. Returns {@link Optional#empty()} on <b>any</b> carrier-side or
     * transport-side failure so {@code calcShipFee} can stay non-throwing.
     */
    Optional<FedexRate> quoteRate(String apiKey, double weightGram, String targetCountry);
}
