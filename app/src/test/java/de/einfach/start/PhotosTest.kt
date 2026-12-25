package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotosTest {
    private var id = 0L
    private fun photo(folder: String, name: String = "a.jpg", taken: Long? = null) = Photo(++id, folder, name, taken)

    @Test fun folderNamesBecomeWords() {
        assertEquals(FolderName("Dezember 2016", "2016-12"), Photos.folderName("2016-12"))
        assertEquals(FolderName("Garten", "2021-08", "August 2021"), Photos.folderName("2021-08_Garten"))
        assertEquals(FolderName("24. Dezember 2016", "2016-12-24"), Photos.folderName("2016-12-24"))
        assertEquals(FolderName("2003", "2003"), Photos.folderName("2003"))
        assertEquals(FolderName("Alte Bilder"), Photos.folderName("Alte_Bilder"))
        // No date after all: left as it is.
        assertEquals(FolderName("2016-13"), Photos.folderName("2016-13"))
        assertEquals(FolderName("12345"), Photos.folderName("12345"))
    }

    @Test fun anyFolderIsShownTheSameWay() {
        val all = listOf(photo("Bilder/Urlaub/Meer"), photo("Bilder/Urlaub"), photo("Bilder/2003"), photo("Bilder/2004-05"), photo("BilderAlt"), photo("DCIM/Camera"))
        val one = Photos.first(all, listOf("bilder", "Fehlt"))
        assertEquals(listOf("Mai 2004", "2003", "Urlaub"), one.albums.map { it.title })
        assertEquals(4, one.count)
        assertEquals(listOf("Meer"), one.albums[2].albums.map { it.title })
        assertEquals(1, one.albums[2].photos.size)
        val two = Photos.first(all, listOf("DCIM/Camera", "Bilder"))
        assertEquals(listOf("Camera", "Bilder"), two.albums.map { it.title })
        // None of them is there: everything, the newest first.
        assertEquals(all.reversed(), Photos.first(all, listOf("Fehlt")).photos)
        assertEquals(0, Photos.first(emptyList(), listOf("Bilder")).count)
        assertNull(Photos.first(emptyList(), emptyList()).cover)
    }

    @Test fun manyFoldersArePutTogetherByYear() {
        val few = (1..10).map { photo("F/2017-%02d".format(it)) }
        assertEquals(10, Photos.first(few, listOf("F")).albums.size)
        val many = Photos.first(few + photo("F/2018-01") + photo("F/Garten"), listOf("F"))
        assertEquals(listOf("Januar 2018", "2017", "Garten"), many.albums.map { it.title })
        assertEquals("Januar 2017", many.albums[1].albums.first().title)
        assertEquals(12, many.count)
    }

    @Test fun photosAreInTheOrderTheyWereTaken() {
        val all = listOf(photo("F", "20191226_142726.jpg"), photo("F", "IMG-20191208-WA0003.jpg"), photo("F", "x.jpg", 1575806400000), photo("F", "DSCF0002.JPG"), photo("F", "DSCF0001.JPG"))
        assertEquals(listOf("DSCF0001.JPG", "DSCF0002.JPG", "IMG-20191208-WA0003.jpg", "x.jpg", "20191226_142726.jpg"), Photos.first(all, listOf("F")).photos.map { it.name })
    }

    @Test fun helperChoosesFromEveryLevel() {
        val all = listOf(photo("Fotos/2003"), photo("DCIM/Camera"), photo("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"))
        assertEquals(listOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images", "DCIM", "DCIM/Camera", "Fotos", "Fotos/2003"), Photos.folders(all))
    }
}
