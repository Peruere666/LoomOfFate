package com.loomoffate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SmokeTest {
    @Test
    void modIdMatchesContract() {
        assertEquals("loomoffate", LoomOfFateClient.MOD_ID);
    }
}
