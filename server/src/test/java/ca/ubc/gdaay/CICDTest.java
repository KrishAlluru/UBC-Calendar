package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CICDTest {

    @Test
    void runsExpectedJavaVersion() {
        assertEquals(25, Runtime.version().feature());
    }
}
