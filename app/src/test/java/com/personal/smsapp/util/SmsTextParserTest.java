package com.personal.smsapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class SmsTextParserTest {

    // ── OTP ──────────────────────────────────────────────────────────────────

    private static String otp(String body) {
        SmsTextParser.Otp o = SmsTextParser.findOtp(body);
        return o == null ? null : o.code;
    }

    @Test
    public void findsCommonOtpShapes() {
        assertEquals("482913", otp("Your OTP is 482913. Do not share it."));
        assertEquals("482913", otp("482913 is your verification code for Daraz."));
        assertEquals("123456", otp("G-123456 is your Google verification code."));
        assertEquals("123456", otp("Your WhatsApp code: 123-456. Don't share this code with others"));
        assertEquals("7781", otp("Use 7781 to log in to your account."));
        assertEquals("55120934", otp("Your one-time password is 55120934"));
        assertEquals("904117", otp("OTP for your txn of LKR 5,000.00 at KEELLS is 904117. Valid for 3 mins."));
        assertEquals("246810", otp("<#> Your Uber code: 246810 qlRnn4A1sbt"));
    }

    @Test
    public void highlightsTheCodeInPlace() {
        String body = "Your OTP is 482913.";
        SmsTextParser.Otp o = SmsTextParser.findOtp(body);
        assertNotNull(o);
        assertEquals("482913", body.substring(o.start, o.end));
    }

    @Test
    public void ignoresNonCodes() {
        assertNull(otp("Hey, are we still meeting at 5?"));
        assertNull(otp("Never share your OTP. Call: 0112 303 050"));
        assertNull(otp("Your A/C 1234 debited Rs. 1,250.00 at SUPERMARKET"));
        assertNull(otp("Payment of LKR 12500.00 received. Thank you."));
        assertNull(otp("Your password expires in 2026, please call 1919"));
        assertNull(otp("Card ending 4521 was used for USD 25.00"));
    }

    // ── Links ────────────────────────────────────────────────────────────────

    @Test
    public void findsUrlsWithAndWithoutScheme() {
        List<SmsTextParser.Link> links = SmsTextParser.findLinks(
                "Track it at https://track.example.com/a?b=1. Or visit www.mybank.lk, or bit.ly/3xYz!");
        assertEquals(3, links.size());
        assertEquals("https://track.example.com/a?b=1", links.get(0).text);
        assertEquals("www.mybank.lk", links.get(1).text);
        assertEquals("https://www.mybank.lk", links.get(1).target);
        assertEquals("bit.ly/3xYz", links.get(2).text);
        for (SmsTextParser.Link l : links) assertEquals(SmsTextParser.Kind.URL, l.kind);
    }

    @Test
    public void doesNotLinkAmountsOrAbbreviations() {
        assertTrue(SmsTextParser.findLinks("Rs.500 off till 5 p.m. today, e.g. on shoes").isEmpty());
    }

    @Test
    public void findsEmailBeforeItsDomain() {
        List<SmsTextParser.Link> links = SmsTextParser.findLinks("Write to help@example.com today");
        assertEquals(1, links.size());
        assertEquals(SmsTextParser.Kind.EMAIL, links.get(0).kind);
        assertEquals("help@example.com", links.get(0).target);
    }

    @Test
    public void findsPhoneNumbers() {
        List<SmsTextParser.Link> links = SmsTextParser.findLinks(
                "Call 0112 303 050 or +94 77 123 4567 for help.");
        assertEquals(2, links.size());
        assertEquals(SmsTextParser.Kind.PHONE, links.get(0).kind);
        assertEquals("0112303050", links.get(0).target);
        assertEquals("0112 303 050", links.get(0).text);
        assertEquals("+94771234567", links.get(1).target);
    }

    @Test
    public void doesNotLinkCodesAmountsOrAccounts() {
        assertTrue(SmsTextParser.findLinks("Your OTP is 482913").isEmpty());
        assertTrue(SmsTextParser.findLinks("Balance LKR 1234567890").isEmpty());
        assertTrue(SmsTextParser.findLinks("A/C 1234567890 credited").isEmpty());
    }
}
