package com.lucasarvelo.territory.reader;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Raw station object from the live MITECO endpoint ({@code ListaEESSPrecio[]}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FuelLiveStation(
        @JsonProperty("IDEESS") String id,
        @JsonProperty("Rótulo") String brand,
        @JsonProperty("Dirección") String address,
        @JsonProperty("Localidad") String town,
        @JsonProperty("Municipio") String municipality,
        @JsonProperty("IDMunicipio") String municipalityId,
        @JsonProperty("Provincia") String province,
        @JsonProperty("IDProvincia") String provinceCode,
        @JsonProperty("C.P.") String postalCode,
        @JsonProperty("Latitud") String latitude,
        @JsonProperty("Longitud (WGS84)") String longitude,
        @JsonProperty("Precio Gasoleo A") String dieselA,
        @JsonProperty("Precio Gasolina 95 E5") String petrol95,
        @JsonProperty("Tipo Venta") String saleType,
        @JsonProperty("Horario") String schedule) {
}
