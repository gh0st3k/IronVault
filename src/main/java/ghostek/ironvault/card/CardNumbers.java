package ghostek.ironvault.card;

import java.security.SecureRandom;
import java.util.regex.Pattern;

public final class CardNumbers {

    // Fictional issuer prefix, so our card numbers never belong to a real card network
    public static final String PREFIX = "999999";

    private static final int RANDOM_DIGITS = 9;

    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d{16}");

    // SecureRandom, not Random: the digits of a card number must not be predictable from earlier ones
    private static final SecureRandom RANDOM = new SecureRandom();

    private CardNumbers() {
        // Utility class: only static methods, no instances
    }

    /* 16 digits: our prefix, 9 random digits and the Luhn check digit. */
    public static String generate() {
        StringBuilder payload = new StringBuilder(PREFIX);
        for (int i = 0; i < RANDOM_DIGITS; i++) {
            payload.append(RANDOM.nextInt(10));
        }
        // The check digit will be the rightmost one, so the digit next to it is the first one doubled
        int sum = luhnSum(payload.toString(), true);
        return payload.append((10 - sum % 10) % 10).toString();
    }

    /* True for 16 digits whose Luhn sum is a multiple of 10. */
    public static boolean isValid(String number) {
        if (number == null || !NUMBER_PATTERN.matcher(number).matches()) {
            return false;
        }
        return luhnSum(number, false) % 10 == 0;
    }

    /* "9999991234565678" -> "**** **** **** 5678": the only form of the number that leaves the server. */
    public static String mask(String number) {
        return "**** **** **** " + number.substring(number.length() - 4);
    }

    // Luhn: from the right, every second digit is doubled, and a result over 9 counts as its two digits added
    // (subtracting 9 gives the same). doubleRightmost says whether that doubling starts at the last digit
    private static int luhnSum(String digits, boolean doubleRightmost) {
        int sum = 0;
        boolean doubled = doubleRightmost;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (doubled) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubled = !doubled;
        }
        return sum;
    }
}
