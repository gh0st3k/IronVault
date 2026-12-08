package ghostek.ironvault.account;

import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

public final class Iban {

    public static final String COUNTRY = "ES";
    // Fictional bank code, so our IBANs never belong to a real bank
    public static final String BANK_CODE = "9999";
    public static final String BRANCH_CODE = "0001";

    private static final long MAX_ACCOUNT_NUMBER = 9_999_999_999L;

    // Official weights of the Spanish control digits, one for each of the 10 digits
    private static final int[] CONTROL_WEIGHTS = {1, 2, 4, 8, 5, 10, 9, 7, 3, 6};

    private static final Pattern IBAN_PATTERN = Pattern.compile(COUNTRY + "\\d{22}");

    private static final BigInteger NINETY_SEVEN = BigInteger.valueOf(97);

    private Iban() {
        // Utility class: only static methods, no instances
    }

    /* Builds the IBAN of one of our accounts: 1 -> "ES8099990001450000000001". */
    // Account numbers come from account_number_seq, which starts at 1: 0 is no account, as the message says
    public static String generate(long accountNumber) {
        if (accountNumber < 1 || accountNumber > MAX_ACCOUNT_NUMBER) {
            throw new IllegalArgumentException("Account number must have between 1 and 10 digits");
        }

        // Digits are padded by hand: String.format would use the digits of the server's language
        String digits = Long.toString(accountNumber);
        String account = "0".repeat(10 - digits.length()) + digits;
        String bban = BANK_CODE + BRANCH_CODE + controlDigits(BANK_CODE + BRANCH_CODE, account) + account;

        // "142800" is ES as numbers (E=14, S=28) plus 00 in the place of the check digits.
        // 98 - remainder is the value that makes the complete number leave remainder 1
        int check = 98 - mod97(bban + "142800");
        return COUNTRY + (check < 10 ? "0" : "") + check + bban;
    }

    /* Removes any whitespace (spaces, tabs, newlines) and uppercases: "es80 9999 ..." -> "ES809999...". */
    public static String normalize(String iban) {
        if (iban == null) {
            return null;
        }
        // A pasted IBAN can bring tabs or newlines; \s matches them all, like in DocumentValidator.normalize
        return iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    /* True only for Spanish IBANs whose check digits (02 to 98) and control digits are both right. */
    public static boolean isValid(String iban) {
        String normalized = normalize(iban);
        if (normalized == null || !IBAN_PATTERN.matcher(normalized).matches()) {
            return false;
        }

        // ISO 13616 check digits go from 02 to 98. 00, 01 and 99 would pass mod-97 as a second
        // spelling of the IBANs with 97, 98 and 02, which no bank issues
        int checkDigits = Integer.parseInt(normalized.substring(2, 4));
        if (checkDigits < 2 || checkDigits > 98) {
            return false;
        }

        // The standard moves the first 4 characters to the end and turns letters into numbers.
        // The pattern only lets ES through, so the letters are always 14 and 28
        String bban = normalized.substring(4);
        if (mod97(bban + "1428" + normalized.substring(2, 4)) != 1) {
            return false;
        }

        String control = bban.substring(8, 10);
        return control.equals(controlDigits(bban.substring(0, 8), bban.substring(10)));
    }

    // The first digit protects bank and branch, the second one the account number
    private static String controlDigits(String bankAndBranch, String account) {
        return "" + controlDigit("00" + bankAndBranch) + controlDigit(account);
    }

    private static int controlDigit(String tenDigits) {
        int sum = 0;
        for (int i = 0; i < CONTROL_WEIGHTS.length; i++) {
            sum += (tenDigits.charAt(i) - '0') * CONTROL_WEIGHTS[i];
        }
        int result = 11 - sum % 11;
        // 10 and 11 do not fit in one digit: the Spanish rule turns them into 1 and 0
        return switch (result) {
            case 10 -> 1;
            case 11 -> 0;
            default -> result;
        };
    }

    // BigInteger because the number has 26 digits and a long only holds 18 safely
    private static int mod97(String number) {
        return new BigInteger(number).mod(NINETY_SEVEN).intValue();
    }
}
