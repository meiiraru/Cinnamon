package cinnamon.math;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Math Tests")
class MathsTest {

    @Test
    @DisplayName("Parse Range")
    void testParseRange() {
        //test for valid ranges
        assertArrayEquals(new int[]{3, 4, 5, 6, 7}, Maths.parseRange("3..7"));
        assertArrayEquals(new int[]{-5, -4, -3, -2, -1, 0, 1, 2}, Maths.parseRange("-5..2"));
        assertArrayEquals(new int[]{2, 1, 0, -1, -2}, Maths.parseRange("2..-2"));
        assertArrayEquals(new int[]{7}, Maths.parseRange("7..7"));

        //test for non range string
        assertArrayEquals(new int[]{5}, Maths.parseRange("5"));

        //test for invalid strings
        assertThrows(NumberFormatException.class, () -> Maths.parseRange("wawa"));
    }
}
