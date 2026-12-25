package dev.abyssloader;

import org.dimdev.utils.ReflectionUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReflectionUtilsTest {
    enum Dual {
        ONLY(7);

        final String label;

        Dual(int value) {
            this.label = "int:" + value;
        }

        Dual(String value) {
            this.label = "str:" + value;
        }
    }

    enum Wide {
        ONLY(1L);

        final String label;

        Wide(float value) {
            this.label = "float:" + value;
        }

        Wide(long value) {
            this.label = "long:" + value;
        }
    }

    @Test
    void selectsTheConstructorThatMatchesTheArguments() {
        // Enum constructors have the synthetic name and ordinal first.
        Dual fromInt = ReflectionUtils.makeEnumInstance(Dual.class, "CUSTOM", 0, 7);
        assertEquals("int:7", fromInt.label);

        Dual fromString = ReflectionUtils.makeEnumInstance(Dual.class, "CUSTOM", 0, "hello");
        assertEquals("str:hello", fromString.label);

        Dual fromNull = ReflectionUtils.makeEnumInstance(Dual.class, new Object[]{"CUSTOM", 0, null});
        assertEquals("str:null", fromNull.label);

        // int -> long is preferred over int -> float, as in Java overload resolution.
        Wide widened = ReflectionUtils.makeEnumInstance(Wide.class, "CUSTOM", 0, 7);
        assertEquals("long:7", widened.label);

        assertThrows(IllegalArgumentException.class,
                () -> ReflectionUtils.makeEnumInstance(Dual.class, "CUSTOM", 0, new Object()));
        assertThrows(IllegalArgumentException.class,
                () -> ReflectionUtils.makeEnumInstance(Dual.class));
    }
}
