package com.studybrowser.secure.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetMediaPolicyTest {

    @Test
    fun `allows meet host`() {
        assertTrue(MeetMediaPolicy.isMediaRequestAllowed("https://meet.google.com/"))
        assertTrue(MeetMediaPolicy.isMediaRequestAllowed("https://meet.google.com/abc-defg-hij"))
    }

    @Test
    fun `allows meet subdomains`() {
        assertTrue(MeetMediaPolicy.isMediaRequestAllowed("https://room.meet.google.com/"))
    }

    @Test
    fun `denies non-meet educational hosts`() {
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("https://classroom.google.com/"))
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("https://drive.google.com/"))
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("https://www.google.com/"))
    }

    @Test
    fun `denies non-https spoofed and unrelated hosts`() {
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("http://meet.google.com/"))
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("https://meet.google.com.evil.example/"))
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("https://instagram.com/"))
        assertFalse(MeetMediaPolicy.isMediaRequestAllowed("intent://meet.google.com/"))
    }
}
