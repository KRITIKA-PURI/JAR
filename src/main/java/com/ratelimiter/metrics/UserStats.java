package com.ratelimiter.metrics;

import java.util.Comparator;

/**
 * Request counts for one user at one moment.
 *
 * @param userId   the user
 * @param accepted requests answered 200
 * @param rejected requests answered 429
 */
public record UserStats(String userId, long accepted, long rejected) {

    /**
     * Orders ids "naturally": user-2 before user-10 (plain string order would put
     * user-10 first because '1' sorts before '2').
     */
    public static final Comparator<UserStats> BY_USER_ID =
            Comparator.comparing(UserStats::userId, UserStats::compareIds);

    /** Most-rejected users first; ties broken by user id. */
    public static final Comparator<UserStats> BY_REJECTED_DESC =
            Comparator.comparingLong(UserStats::rejected).reversed().thenComparing(BY_USER_ID);

    public long total() {
        return accepted + rejected;
    }

    /** Accepted share in percent (0-100); 100 when there have been no requests yet. */
    public double acceptanceRate() {
        return total() == 0 ? 100.0 : 100.0 * accepted / total();
    }

    /** Compares the text before the trailing number, then the number itself. */
    public static int compareIds(String a, String b) {
        int aDigits = trailingDigitsStart(a);
        int bDigits = trailingDigitsStart(b);
        String aPrefix = a.substring(0, aDigits);
        String bPrefix = b.substring(0, bDigits);
        boolean bothNumbered = aDigits < a.length() && bDigits < b.length();
        if (!bothNumbered || !aPrefix.equals(bPrefix)) {
            return a.compareTo(b);
        }
        // Compare as numbers: a shorter digit string (ignoring leading zeros) is smaller.
        String aNum = stripLeadingZeros(a.substring(aDigits));
        String bNum = stripLeadingZeros(b.substring(bDigits));
        if (aNum.length() != bNum.length()) {
            return Integer.compare(aNum.length(), bNum.length());
        }
        return aNum.compareTo(bNum);
    }

    private static int trailingDigitsStart(String s) {
        int i = s.length();
        while (i > 0 && Character.isDigit(s.charAt(i - 1))) {
            i--;
        }
        return i;
    }

    private static String stripLeadingZeros(String digits) {
        int i = 0;
        while (i < digits.length() - 1 && digits.charAt(i) == '0') {
            i++;
        }
        return digits.substring(i);
    }
}
