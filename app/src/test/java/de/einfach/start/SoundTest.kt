package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundTest {
    @Test fun everyTapMovesExactlyOneBar() {
        // Android's ranges: calls on the phone have 8 steps, music 15, some devices more.
        for (max in 8..30) for (level in 0..LEVELS) assertEquals("$level of $max", level, levelOf(volumeOf(level, max), max))
    }
}
