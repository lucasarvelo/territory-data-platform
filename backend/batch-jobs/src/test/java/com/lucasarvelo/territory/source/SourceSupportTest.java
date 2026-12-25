package com.lucasarvelo.territory.source;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceSupportTest {

    @Test
    void parsesSpanishNumbersAndBlankValues() {
        assertEquals(2222, RawValues.parseSpanishInt("2.222"));
        assertEquals(0, RawValues.parseSpanishInt("0"));
        assertNull(RawValues.parseSpanishInt("."));
        assertNull(RawValues.parseSpanishInt(""));
        assertNull(RawValues.parseSpanishInt(null));
        assertNull(RawValues.parseSpanishInt("12a"));

        assertEquals(new BigDecimal("1.539"), RawValues.parseDecimalOrNull("1,539"));
        assertEquals(new BigDecimal("1.539"), RawValues.parseDecimalOrNull("1.539"));
        assertEquals(0, new BigDecimal("-0.5").compareTo(RawValues.parseDecimalOrNull("-0,5")));
        assertNull(RawValues.parseDecimalOrNull(""));
        assertNull(RawValues.parseDecimalOrNull("n/a"));
    }

    @Test
    void normalizesBilingualNamesIntoMatchingVariants() {
        List<String> ine = NameNormalizer.variants("Alcoi/Alcoy");
        List<String> misteco = NameNormalizer.variants("Alcoy/Alcoi");
        assertTrue(ine.contains("alcoi"));
        assertTrue(ine.contains("alcoy"));
        assertTrue(ine.stream().anyMatch(misteco::contains), "bilingual names should share a variant");
        assertTrue(NameNormalizer.variants("Palma de Mallorca").contains("palma"));
        assertTrue(NameNormalizer.variants("Puig de Santa Maria, el").contains("el puig de santa maria"));
        assertTrue(NameNormalizer.variants("Alegría-Dulantzi").contains("alegria dulantzi"));
    }

    @Test
    void resolvesMunicipalityOnlyWithinSameProvince() {
        MunicipalityIndex index = MunicipalityIndex.fromEntries(List.of(
                new MunicipalityIndex.MunicipalityName("02001", "Abengibre"),
                new MunicipalityIndex.MunicipalityName("07040", "Palma")));
        assertEquals(Optional.of("02001"), index.resolve("02", "Abengibre"));
        assertEquals(Optional.of("02001"), index.resolve("2", "ABENGIBRE"));
        assertEquals(Optional.of("07040"), index.resolve("07", "Palma de Mallorca"));
        assertTrue(index.resolve("03", "Abengibre").isEmpty());
        assertTrue(index.resolve("02", "Ghost Town").isEmpty());
        assertEquals(Optional.of("02001"), index.resolveByCode("02001"));
        assertTrue(index.resolveByCode("123").isEmpty());
    }

    @Test
    void parsesQuotedCsvFields() {
        assertEquals(List.of("a,b", "c", "d"), CsvSupport.parseLine("\"a,b\",c,d", ','));
        assertEquals(List.of("say \"hi\"", "x"), CsvSupport.parseLine("\"say \"\"hi\"\"\",x", ','));
        assertEquals(List.of("simple", ""), CsvSupport.parseLine("simple,", ','));
        assertEquals(4, CsvSupport.parseLine("44001 Ababuj;Total;2026;80", ';').size());
    }
}
