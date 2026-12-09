package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;

public class IssnBarcodeTest {
    @Test public void decodesSerialPrefixAndReconstructsIssnCheckDigit(){
        assertEquals("2049-3630",Issn.fromEan13("9772049363002"));
        assertEquals("2434-561X",Issn.fromEan13("9772434561006"));
        assertEquals("1144-875X",Issn.fromEan13("9771144875007"));
        assertEquals("1234-5679",Issn.fromEan13("9771234567003"));
    }
    @Test public void publisherVariantDigitsDoNotChangeTheIssn(){
        assertEquals("2049-3630",Issn.fromEan13("9772049363422"));
    }
    @Test public void rejectsWrongGtinChecksumWrongPrefixAndMalformedInput(){
        for(String raw:new String[]{null,"","9772049363003","9780306406157","4006381333931","20493630","977204936300","97720493630022","9770000000001","97720493630X2"})
            assertNull(raw,Issn.fromEan13(raw));
    }
}
