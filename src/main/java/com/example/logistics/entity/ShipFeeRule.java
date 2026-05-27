package com.example.logistics.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "ship_fee_rule")
public class ShipFeeRule {

    @Id
    private Long id;

    @Column(name = "channel_id", nullable = false)
    private Long channelId;

    @Column(name = "target_country", nullable = false, length = 8)
    private String targetCountry;

    @Column(name = "weight_lower_g", nullable = false)
    private Double weightLowerG;

    @Column(name = "weight_upper_g", nullable = false)
    private Double weightUpperG;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal fee;

    @Column(name = "currency_code", nullable = false, length = 8)
    private String currencyCode;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getChannelId() { return channelId; }
    public void setChannelId(Long channelId) { this.channelId = channelId; }

    public String getTargetCountry() { return targetCountry; }
    public void setTargetCountry(String targetCountry) { this.targetCountry = targetCountry; }

    public Double getWeightLowerG() { return weightLowerG; }
    public void setWeightLowerG(Double weightLowerG) { this.weightLowerG = weightLowerG; }

    public Double getWeightUpperG() { return weightUpperG; }
    public void setWeightUpperG(Double weightUpperG) { this.weightUpperG = weightUpperG; }

    public BigDecimal getFee() { return fee; }
    public void setFee(BigDecimal fee) { this.fee = fee; }

    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }
}
