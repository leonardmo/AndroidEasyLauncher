package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundTest {
    @Test fun everyTapMovesExactlyOneBar() {
        // Android's ranges: calls have 5 to 15 steps, music 15, some devices more.
        for (max in 1..30) for (level in 0..levelsFor(max)) assertEquals("$level of $max", level, levelOf(volumeOf(level, max), max))
    }
}
