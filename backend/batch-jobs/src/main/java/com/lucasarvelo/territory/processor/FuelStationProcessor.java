package com.lucasarvelo.territory.processor;

import com.lucasarvelo.territory.domain.FuelStationRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.source.MunicipalityIndex;
import org.springframework.batch.item.ItemProcessor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.Supplier;

/**
 * Validates stations and resolves their 5-digit INE municipality code when unresolved.
 * The municipality index is loaded lazily on the first resolution so it sees the raw
 * population/companies data produced by earlier jobs in the same refresh.
 */
public class FuelStationProcessor implements ItemProcessor<FuelStationRecord, FuelStationRecord> {

    private final Supplier<MunicipalityIndex> indexSupplier;
    private MunicipalityIndex municipalityIndex;

    public FuelStationProcessor(Supplier<MunicipalityIndex> indexSupplier) {
        this.indexSupplier = indexSupplier;
    }

    public FuelStationProcessor(MunicipalityIndex municipalityIndex) {
        this.indexSupplier = () -> municipalityIndex;
        this.municipalityIndex = municipalityIndex;
    }

    private MunicipalityIndex index() {
        if (municipalityIndex == null) {
            municipalityIndex = indexSupplier.get();
            if (municipalityIndex == null) {
                municipalityIndex = MunicipalityIndex.empty();
            }
        }
        return municipalityIndex;
    }

    @Override
    public FuelStationRecord process(FuelStationRecord item) {
        String stationId = item.stationId() == null ? "" : item.stationId().trim();
        if (stationId.isEmpty()) {
            throw new InvalidSourceRecordException("Fuel station without IDEESS identifier");
        }
        String municipalityCode = null;
        if (item.municipalityCode() != null && item.municipalityCode().matches("\\d{5}")) {
            municipalityCode = item.municipalityCode();
        }
        if (municipalityCode == null) {
            municipalityCode = index().resolve(item.provinceCode(), item.municipalityName()).orElse(null);
        }
        return new FuelStationRecord(
                stationId,
                item.brand(),
                item.address(),
                item.town(),
                item.municipalityName(),
                municipalityCode,
                item.province(),
                item.provinceCode(),
                item.postalCode(),
                item.latitude(),
                item.longitude(),
                normalizePrice(item.dieselA()),
                normalizePrice(item.petrol95()),
                item.saleType(),
                item.schedule());
    }

    private static BigDecimal normalizePrice(BigDecimal price) {
        return price == null ? null : price.setScale(3, RoundingMode.HALF_UP);
    }
}
