package com.billstack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class FirebaseAuthRequest {

    @NotBlank(message = "Firebase ID token is required")
    @Size(max = 8192, message = "Invalid Firebase ID token")
    private String idToken;

    @Size(max = 120, message = "Name must not exceed 120 characters")
    private String name;

    @Size(max = 100, message = "Business type must not exceed 100 characters")
    private String businessType;

    @Size(max = 100, message = "Country must not exceed 100 characters")
    private String country;

    @Size(max = 10, message = "Currency must not exceed 10 characters")
    private String currency;

    public FirebaseAuthRequest() {}

    public String getIdToken() { return idToken; }
    public void setIdToken(String idToken) { this.idToken = idToken; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getBusinessType() { return businessType; }
    public void setBusinessType(String businessType) { this.businessType = businessType; }

    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}
