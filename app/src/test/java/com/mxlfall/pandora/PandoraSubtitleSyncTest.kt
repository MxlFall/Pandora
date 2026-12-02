package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test

class PandoraSubtitleSyncTest {
    @Test fun delay(){val s="1\n00:00:01,000 --> 00:00:03,000\nOlá\n";assertTrue(PandoraSubtitleSync.shiftSrt(s,500).contains("00:00:01,500 --> 00:00:03,500"))}
    @Test fun advanceClipsAtZero(){val s="1\n00:00:01,000 --> 00:00:03,000\nOlá\n";assertTrue(PandoraSubtitleSync.shiftSrt(s,-2000).contains("00:00:00,000 --> 00:00:01,000"))}
    @Test(expected=IllegalArgumentException::class) fun invalid(){PandoraSubtitleSync.shiftSrt("invalid",1000)}
}
