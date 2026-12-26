package app.swipeclean

import app.swipeclean.core.data.Use
import app.swipeclean.core.data.storageUse
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageTest {
    @get:Rule val folder = TemporaryFolder()

    private fun write(path: String, bytes: Int) =
        File(folder.root, path).apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(bytes))

    @Test
    fun filesAreCountedByKindLargestFirst() {
        write("files/faces/a.jpg", 10)
        write("databases/swipeclean.db", 30)
        write("databases/swipeclean.db-wal", 40)
        write("code_cache/x", 5)
        write("no_backup/y", 1)

        val use = storageUse(folder.root)

        assertEquals(
            listOf(Use("Names and indexes", 70), Use("Face pictures", 10), Use("Cache", 5), Use("Other", 1)),
            use.kinds,
        )
        assertEquals("databases/swipeclean.db-wal", use.largest.first().name)
    }
}
