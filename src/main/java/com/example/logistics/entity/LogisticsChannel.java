package com.example.logistics.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "logistics_channel")
public class LogisticsChannel {

    @Id
    private Long id;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "provider_code", nullable = false, length = 32)
    private String providerCode;

    @Column(name = "auth_json", length = 512)
    private String authJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getProviderCode() { return providerCode; }
    public void setProviderCode(String providerCode) { this.providerCode = providerCode; }

    public String getAuthJson() { return authJson; }
    public void setAuthJson(String authJson) { this.authJson = authJson; }
}
