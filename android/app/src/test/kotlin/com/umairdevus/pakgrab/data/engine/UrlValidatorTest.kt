package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun `valid https url passes`() {
        assertTrue(UrlValidator.isValid("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun `valid http url passes`() {
        assertTrue(UrlValidator.isValid("http://example.com/video"))
    }

    @Test
    fun `ftp scheme is rejected`() {
        assertFalse(UrlValidator.isValid("ftp://example.com/file"))
    }

    @Test
    fun `empty string is rejected`() {
        assertFalse(UrlValidator.isValid(""))
    }

    @Test
    fun `plain text is rejected`() {
        assertFalse(UrlValidator.isValid("not a url"))
    }

    @Test
    fun `url with pipe metacharacter is rejected`() {
        assertFalse(UrlValidator.isValid("https://example.com/v?id=1|rm -rf /"))
    }

    @Test
    fun `url with ampersand metacharacter is rejected`() {
        // &-separated query params are fine in HTTP but bare & in this test
        // is a shell metacharacter — verify the check catches it even inside a URL
        assertFalse(UrlValidator.isValid("https://example.com/v?id=1&evil=1\$HOME"))
    }

    @Test
    fun `url with dollar sign is rejected`() {
        assertFalse(UrlValidator.isValid("https://example.com/\$HOME"))
    }

    @Test
    fun `url with backtick is rejected`() {
        assertFalse(UrlValidator.isValid("https://example.com/`id`"))
    }

    @Test
    fun `url with semicolon is rejected`() {
        assertFalse(UrlValidator.isValid("https://example.com/;rm -rf /"))
    }

    @Test
    fun `url with newline is rejected`() {
        assertFalse(UrlValidator.isValid("https://example.com/video\necho evil"))
    }

    @Test
    fun `url with empty host is rejected`() {
        // "https:///path" parses but has an empty host
        assertFalse(UrlValidator.isValid("https:///path/to/resource"))
    }

    @Test
    fun `validate returns url when valid`() {
        val url = "https://www.youtube.com/watch?v=abc"
        val result = UrlValidator.validate(url)
        assertTrue(result == url)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate throws for invalid url`() {
        UrlValidator.validate("ftp://example.com")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate throws for shell metacharacter`() {
        UrlValidator.validate("https://example.com/|evil")
    }
}
