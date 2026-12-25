package com.lucasarvelo.territory.processor;

import com.lucasarvelo.territory.domain.CompaniesRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import org.springframework.batch.item.ItemProcessor;

/** Validates companies rows before writing to the raw table. */
public class CompaniesProcessor implements ItemProcessor<CompaniesRecord, CompaniesRecord> {

    @Override
    public CompaniesRecord process(CompaniesRecord item) {
        if (item.municipalityCode() == null || !item.municipalityCode().matches("\\d{5}")) {
            throw new InvalidSourceRecordException("Invalid municipality code: " + item.municipalityCode());
        }
        if (item.municipalityName() == null || item.municipalityName().isBlank()) {
            throw new InvalidSourceRecordException("Missing municipality name for " + item.municipalityCode());
        }
        if (item.province() == null || item.province().isBlank()) {
            throw new InvalidSourceRecordException("Missing province for " + item.municipalityCode());
        }
        if (item.year() < 1900 || item.year() > 2200) {
            throw new InvalidSourceRecordException("Invalid year for " + item.municipalityCode());
        }
        if (item.companies() < 0) {
            throw new InvalidSourceRecordException("Negative companies for " + item.municipalityCode());
        }
        return new CompaniesRecord(
                item.municipalityCode().trim(),
                item.municipalityName().trim(),
                item.province().trim(),
                item.year(),
                item.companies());
    }
}
