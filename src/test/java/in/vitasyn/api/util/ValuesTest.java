package in.vitasyn.api.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ValuesTest {
    @Test
    void validatesEmailsAndInternationalPhoneNumbers() {
        assertTrue(Values.email("Person@example.com").equals("person@example.com"));
        assertNull(Values.email("not-an-email"));
        assertTrue(Values.validPhone("+919876543210"));
        assertFalse(Values.validPhone("123"));
    }
}
