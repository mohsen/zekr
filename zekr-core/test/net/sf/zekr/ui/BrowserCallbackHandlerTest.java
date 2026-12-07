package net.sf.zekr.ui;

import junit.framework.TestCase;

public class BrowserCallbackHandlerTest extends TestCase {
    public void testParseJavaScriptNumbersAndStrings() {
        assertEquals(2, BrowserCallbackHandler.parseInteger(2.0));
        assertEquals(3, BrowserCallbackHandler.parseInteger(" 3 "));
    }

    public void testRejectFractionalAndOutOfRangeNumbers() {
        for (double value : new double[] { 1.5, Double.NaN, Double.POSITIVE_INFINITY, 2147483648.0 }) {
            try {
                BrowserCallbackHandler.parseInteger(value);
                fail("Expected an invalid number: " + value);
            } catch (NumberFormatException expected) {
                // Invalid JavaScript numbers must not be silently truncated.
            }
        }
    }
}
