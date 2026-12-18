package com.personal.smsapp.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the useful bits in an SMS body: one-time codes, links, e-mail addresses and phone numbers.
 * Plain Java (no Android classes), so it runs in plain JVM unit tests.
 */
public final class SmsTextParser {

    private SmsTextParser() {}

    // ── Links ────────────────────────────────────────────────────────────────

    public enum Kind { URL, EMAIL, PHONE }

    /** A span of the body that can be tapped. */
    public static final class Link {
        public final Kind   kind;
        public final int    start;
        public final int    end;
        /** The text as it appears in the message. */
        public final String text;
        /** What to open: a full URL ("https://…"), the bare e-mail address, or the dialable number. */
        public final String target;

        Link(Kind kind, int start, int end, String text, String target) {
            this.kind   = kind;
            this.start  = start;
            this.end    = end;
            this.text   = text;
            this.target = target;
        }

        @Override
        public String toString() {
            return kind + "[" + text + " -> " + target + "]";
        }
    }

    private static final Pattern EMAIL = Pattern.compile(
            "(?<![\\w.+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,24}(?![\\w-])");

    /** Common TLDs, so bare domains ("bit.ly/x", "mybank.lk") link without matching "Rs.500" or "a.m". */
    private static final String TLDS =
            "com|net|org|info|biz|io|co|me|ly|gl|gd|to|app|dev|page|link|site|online|store|shop|xyz|"
            + "gov|edu|mil|int|lk|in|uk|us|ca|au|nz|sg|my|pk|bd|np|ae|sa|qa|za|ng|ke|de|fr|nl|es|it|"
            + "ru|cn|jp|kr|br|mx|tv|cc|ai|news|club|live|tech|cloud|website|one|asia|eu";

    private static final Pattern URL = Pattern.compile(
            "(?i)(?<![\\w@.-])"
            + "(?:"
            +   "(?:https?|ftp)://[^\\s<>\"]+"                          // explicit scheme
            +   "|www\\.[^\\s<>\"]+"                                    // www.something
            +   "|(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+(?:" + TLDS + ")" // bare domain
            +     "(?![\\w-])(?:[/?#][^\\s<>\"]*)?"
            + ")");

    /**
     * A phone number: optional "+", 9–15 digits, with spaces, dashes, dots or brackets between groups.
     * Shorter runs are left alone: they are codes, amounts and reference numbers far more often.
     */
    private static final Pattern PHONE = Pattern.compile(
            "(?<![\\w+.,/-])(?:\\+|00)?\\(?\\d[\\d\\s().-]{6,20}\\d(?![\\w]|[.,]\\d)");

    /** Trailing characters that end a sentence rather than a URL. */
    private static final String URL_TRAILING_PUNCT = ".,;:!?'\")]}>";

    public static List<Link> findLinks(String body) {
        if (body == null || body.isEmpty()) return Collections.emptyList();
        List<Link> out = new ArrayList<>();

        Matcher m = EMAIL.matcher(body);
        while (m.find()) {
            add(out, new Link(Kind.EMAIL, m.start(), m.end(), m.group(), m.group()));
        }

        m = URL.matcher(body);
        while (m.find()) {
            int start = m.start();
            int end   = trimUrlEnd(body, start, m.end());
            if (end <= start) continue;
            String text = body.substring(start, end);
            String lower = text.toLowerCase(Locale.ROOT);
            String target = lower.startsWith("http://") || lower.startsWith("https://")
                    || lower.startsWith("ftp://") ? text : "https://" + text;
            add(out, new Link(Kind.URL, start, end, text, target));
        }

        m = PHONE.matcher(body);
        while (m.find()) {
            String text = m.group().trim();
            int start = m.start() + m.group().indexOf(text);
            int end   = start + text.length();
            String digits = text.replaceAll("[^\\d+]", "");
            int count = digits.replace("+", "").length();
            if (count < 9 || count > 15) continue;
            if (text.contains("\n")) continue;
            if (looksLikeAmount(body, start) || looksLikeAccount(body, start)) continue;
            add(out, new Link(Kind.PHONE, start, end, text, digits));
        }

        Collections.sort(out, (a, b) -> Integer.compare(a.start, b.start));
        return out;
    }

    /** Adds the link unless it overlaps one already found (earlier kinds win). */
    private static void add(List<Link> out, Link link) {
        for (Link l : out) {
            if (link.start < l.end && l.start < link.end) return;
        }
        out.add(link);
    }

    private static int trimUrlEnd(String body, int start, int end) {
        while (end > start) {
            char c = body.charAt(end - 1);
            if (URL_TRAILING_PUNCT.indexOf(c) < 0) break;
            // Keep a closing bracket that matches an opening one inside the URL (Wikipedia-style).
            if (c == ')' && count(body, start, end, '(') >= count(body, start, end, ')')) break;
            end--;
        }
        return end;
    }

    private static int count(String s, int from, int to, char c) {
        int n = 0;
        for (int i = from; i < to; i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static final Pattern CURRENCY_BEFORE = Pattern.compile(
            "(?i)(?:rs\\.?|lkr|inr|usd|eur|gbp|aud|sgd|myr|\\$|€|£|₹|amount|amt|bal(?:ance)?)\\s*[:.]?\\s*$");

    private static boolean looksLikeAmount(String body, int start) {
        int from = Math.max(0, start - 12);
        return CURRENCY_BEFORE.matcher(body.substring(from, start)).find();
    }

    private static final Pattern ACCOUNT_BEFORE = Pattern.compile(
            "(?i)(?:a/c|acc(?:ount)?|card|ref(?:erence)?|txn|order|id|invoice|bill|no\\.)\\s*[:.#-]?\\s*$");

    private static boolean looksLikeAccount(String body, int start) {
        int from = Math.max(0, start - 16);
        return ACCOUNT_BEFORE.matcher(body.substring(from, start)).find();
    }

    // ── One-time codes ──────────────────────────────────────────────────────

    /** A one-time code found in a message. */
    public static final class Otp {
        /** What to paste: digits only for numeric codes ("123-456" → "123456"). */
        public final String code;
        /** Where the code sits in the body, for highlighting. */
        public final int    start;
        public final int    end;

        Otp(String code, int start, int end) {
            this.code  = code;
            this.start = start;
            this.end   = end;
        }
    }

    /** Words that make a message about a one-time code. */
    private static final Pattern OTP_KEYWORD = Pattern.compile(
            "(?i)\\b(?:otp|one[- ]?time|verification|verify|verifying|security\\s+code|auth(?:entication)?"
            + "|log[- ]?in|sign[- ]?in|passcode|pass\\s*code|pin|2fa|tac|confirmation\\s+code"
            + "|access\\s+code|activation\\s+code|code|kod|codigo|código|password)\\b");

    /**
     * Candidate codes: 4–8 digits, "123-456"/"123 456", or Google-style "G-123456". Not part of a
     * longer number, a decimal amount, a date or a time.
     */
    private static final Pattern OTP_CANDIDATE = Pattern.compile(
            "(?<![\\w.,/:+-])(?<!\\d[ -])"
            + "(?:[A-Z]{1,3}-)?"
            + "(\\d{3}[ -]\\d{3}|\\d{4,8})"
            + "(?![\\w%/:]|[.,]\\d|[ -]?\\d|\\s*(?:%|am\\b|pm\\b))");

    /** Words right before a number that mean it is not the code. */
    private static final Pattern NOT_CODE_BEFORE = Pattern.compile(
            "(?i)(?:call|tel|phone|hotline|contact|dial|ending(?:\\s+(?:in|with))?|a/c|acc(?:ount)?|card"
            + "|no\\.?|x{2,}|\\*{2,}|ref(?:erence)?|txn|order|id|rs\\.?|lkr|inr|usd|\\$|€|£|₹)\\s*[:.#-]?\\s*$");

    private static final int MAX_KEYWORD_DISTANCE = 80;

    /** The one-time code in a message, or null when it doesn't look like one. */
    public static Otp findOtp(String body) {
        if (body == null || body.isEmpty()) return null;

        List<int[]> keywords = new ArrayList<>();
        Matcher k = OTP_KEYWORD.matcher(body);
        while (k.find()) keywords.add(new int[]{k.start(), k.end()});
        if (keywords.isEmpty()) return null;

        Otp best = null;
        int bestDistance = Integer.MAX_VALUE;
        Matcher m = OTP_CANDIDATE.matcher(body);
        while (m.find()) {
            int start = m.start(1);
            int end   = m.end(1);
            String raw = m.group(1);

            String before = body.substring(Math.max(0, m.start() - 16), m.start());
            if (NOT_CODE_BEFORE.matcher(before).find()) continue;
            if (raw.length() == 4 && looksLikeYear(raw)) continue;

            int distance = Integer.MAX_VALUE;
            for (int[] kw : keywords) {
                int d = kw[1] <= start ? start - kw[1] : kw[0] >= end ? kw[0] - end : 0;
                distance = Math.min(distance, d);
            }
            if (distance > MAX_KEYWORD_DISTANCE) continue;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = new Otp(raw.replaceAll("[ -]", ""), start, end);
            }
        }
        return best;
    }

    private static boolean looksLikeYear(String digits) {
        int n = Integer.parseInt(digits);
        return n >= 1990 && n <= 2099;
    }
}
