package com.typiq.update;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SemanticVersionTest {

    @Test
    void parsesValidVersionsAndNormalizesPrefix() {
        SemanticVersion v = SemanticVersion.parse("v0.2.0").orElseThrow();
        assertEquals(0, v.major());
        assertEquals(2, v.minor());
        assertEquals(0, v.patch());
        assertEquals("", v.preRelease());
        assertEquals("0.2.0", v.normalized());

        SemanticVersion twoPart = SemanticVersion.parse("1.4").orElseThrow();
        assertEquals("1.4.0", twoPart.normalized());

        SemanticVersion pre = SemanticVersion.parse("V1.2.3-rc.2+build9").orElseThrow();
        assertEquals("1.2.3-rc.2", pre.normalized());

        assertEquals(Optional.empty(), SemanticVersion.parse(null));
        assertEquals(Optional.empty(), SemanticVersion.parse(""));
        assertEquals(Optional.empty(), SemanticVersion.parse("v"));
        assertEquals(Optional.empty(), SemanticVersion.parse("invalid"));
    }

    @Test
    void ordersVersionsIncludingPreReleasesAndMultiDigitParts() {
        SemanticVersion v020 = SemanticVersion.parse("0.2.0").orElseThrow();
        SemanticVersion v030Alpha = SemanticVersion.parse("0.3.0-alpha.1").orElseThrow();
        SemanticVersion v030Rc2 = SemanticVersion.parse("0.3.0-rc.2").orElseThrow();
        SemanticVersion v030Rc10 = SemanticVersion.parse("0.3.0-rc.10").orElseThrow();
        SemanticVersion v030 = SemanticVersion.parse("0.3.0").orElseThrow();
        SemanticVersion v0100 = SemanticVersion.parse("0.10.0").orElseThrow();

        assertTrue(v030Alpha.isNewerThan(v020));
        assertTrue(v030Rc2.isNewerThan(v030Alpha));
        assertTrue(v030Rc10.isNewerThan(v030Rc2));
        assertTrue(v030.isNewerThan(v030Rc10));
        assertTrue(v0100.isNewerThan(v030));
        assertFalse(v020.isNewerThan(v020));
        assertFalse(v020.isNewerThan(v030));
    }
}
