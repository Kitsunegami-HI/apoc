package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RevivalFeeTest {
    @Test
    void withoutAProviderThereIsNoFee() {
        assertEquals(0, RevivalFee.ABSENT.fee(null));
        assertEquals(RevivalFee.ABSENT, RevivalFee.KEY.absent());
    }
}
