package com.wallaceespindola.pqc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class DemoTest {

    @Test
    void demoRunsEndToEnd() {
        assertDoesNotThrow(() -> Demo.main(new String[0]));
    }
}
