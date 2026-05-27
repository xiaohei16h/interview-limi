package com.example.logistics.provider.dhl;

import java.util.Optional;

/**
 * Carrier-API surface for DHL. Abstracted as an interface so {@link DhlProvider} only depends
 * on the calls it needs — production uses {@link DhlHttpClient} (real HTTP via Spring
 * {@code RestClient}); tests/dev environments use {@link DhlFakeClient} (canned data).
 *
 * <p><b>Error contract.</b> Implementations translate carrier-side failures into the matching
 * Java surface so {@code DhlProvider} stays free of HTTP plumbing:
 * <ul>
 *   <li>{@link #createShipment(String)} and {@link #fetchLabel(String, String)} throw
 *       {@link com.example.logistics.exception.LogisticsException} for any failure
 *       (timeout, 4xx/5xx, malformed payload). The provider's {@code allocateTrackNumber}
 *       and {@code allocateLabel} contracts already surface that as HTTP 409.</li>
 *   <li>{@link #quoteRate(String, double, String)} returns {@link Optional#empty()} for
 *       <i>any</i> failure — the provider's {@code calcShipFee} contract forbids throwing,
 *       so all carrier errors collapse to a {@code NO_RULE_MATCHED} envelope.</li>
 * </ul>
 *
 * <p>This split is the template every HTTP-backed provider should follow: keep the
 * {@code LogisticsProvider} layer pure-Java, push HTTP error mapping down into the client.
 */
public interface DhlClient {

    /**
     * Create a new shipment at DHL and return the carrier-assigned tracking number.
     *
     * @param apiKey value of {@code auth_json.apiKey} stored on the channel.
     * @return non-blank tracking number.
     * @throws com.example.logistics.exception.LogisticsException on any carrier failure.
     */
    String createShipment(String apiKey);

    /**
     * Fetch the printable label URL for an existing tracking number.
     *
     * @return absolute URL to the label asset.
     * @throws com.example.logistics.exception.LogisticsException on any carrier failure.
     */
    String fetchLabel(String apiKey, String trackingNumber);

    /**
     * Quote a shipping rate. Returns {@link Optional#empty()} on <b>any</b> carrier-side or
     * transport-side failure so {@code calcShipFee} can stay non-throwing.
     */
    Optional<DhlRate> quoteRate(String apiKey, double weightGram, String targetCountry);
}
