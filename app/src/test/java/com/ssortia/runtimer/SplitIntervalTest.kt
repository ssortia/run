package com.ssortia.runtimer

import org.junit.Assert.assertEquals
import org.junit.Test

class SplitIntervalTest {
    @Test fun `ползунок содержит все интервалы включая десять минут`() {
        assertEquals(listOf(0, 15, 30, 45, 60, 90, 120, 180, 240, 300, 600), SPLIT_INTERVAL_OPTIONS_SEC)
        assertEquals(SPLIT_INTERVAL_OPTIONS_SEC.size - 2, SPLIT_INTERVAL_SLIDER_STEPS)
        assertEquals(600, sliderToSplitInterval(SPLIT_INTERVAL_OPTIONS_SEC.lastIndex.toFloat()))
    }

    @Test fun `ползунок и интервалы переводятся друг в друга`() {
        SPLIT_INTERVAL_OPTIONS_SEC.forEachIndexed { index, sec ->
            assertEquals(index.toFloat(), splitIntervalToSlider(sec))
            assertEquals(sec, sliderToSplitInterval(index.toFloat()))
        }
    }

    @Test fun `значение приводится к ближайшему, при равном расстоянии к меньшему`() {
        assertEquals(300, snapSplitInterval(450))
        assertEquals(600, snapSplitInterval(599))
        assertEquals(0, snapSplitInterval(-20))
    }

    @Test fun `подпись интервала форматируется`() {
        assertEquals("none", splitIntervalLabel(0, "none", "%d units", "%d min", "%d min %d units"))
        assertEquals("45 units", splitIntervalLabel(45, "none", "%d units", "%d min", "%d min %d units"))
        assertEquals("10 min", splitIntervalLabel(600, "none", "%d units", "%d min", "%d min %d units"))
        assertEquals("1 min 30 units", splitIntervalLabel(90, "none", "%d units", "%d min", "%d min %d units"))
    }
}
