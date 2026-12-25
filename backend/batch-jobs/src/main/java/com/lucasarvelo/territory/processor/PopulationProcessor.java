package com.lucasarvelo.territory.processor;

import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.domain.PopulationRecord;
import org.springframework.batch.item.ItemProcessor;

/** Validates population rows before writing to the raw table. */
public class PopulationProcessor implements ItemProcessor<PopulationRecord, PopulationRecord> {

    @Override
    public PopulationRecord process(PopulationRecord item) {
        if (item.municipalityCode() == null || !item.municipalityCode().matches("\\d{5}")) {
            throw new InvalidSourceRecordException("Invalid municipality code: " + item.municipalityCode());
        }
        if (item.municipalityName() == null || item.municipalityName().isBlank()) {
            throw new InvalidSourceRecordException("Missing municipality name for " + item.municipalityCode());
        }
        if (item.year() < 1900 || item.year() > 2200) {
            throw new InvalidSourceRecordException("Invalid year " + item.year() + " for " + item.municipalityCode());
        }
        if (item.population() < 0) {
            throw new InvalidSourceRecordException("Negative population for " + item.municipalityCode());
        }
        return new PopulationRecord(
                item.municipalityCode().trim(),
                item.municipalityName().trim(),
                item.year(),
                item.population());
    }
}
