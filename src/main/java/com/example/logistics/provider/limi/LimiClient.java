
package com.example.logistics.provider.limi;

import com.example.logistics.exception.LogisticsException;

import java.util.Optional;

public interface LimiClient {

    /**
     * Create a shipment at the carrier and return the assigned tracking number.
     *
     * @throws LogisticsException on any carrier failure (timeout, 4xx/5xx, malformed payload).
     */
    String createShipment(String userToken, String developerToken);

    /**
     * Fetch the printable label URL for an existing tracking number.
     *
     * @throws LogisticsException on any carrier failure.
     */
    String fetchLabel(String userToken, String developerToken, String trackingNumber);

    /**
     * Quote a shipping rate. Returns {@link Optional#empty()} on <b>any</b> failure so the
     * provider's {@code calcShipFee} can stay non-throwing.
     */
    Optional<LimiRate> quoteRate(
            String userToken, String developerToken, double weightGram, String targetCountry);
}
