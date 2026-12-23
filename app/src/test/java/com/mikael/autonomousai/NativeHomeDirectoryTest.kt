package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NativeHomeDirectoryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun preservesWritableHomeInsidePrivateData() {
        val appData = temporaryFolder.newFolder("app-data")
        val files = File(appData, "files").apply { mkdirs() }
        val existingHome = File(appData, "native-home").apply { mkdirs() }

        val selected = NativeHomeDirectory.select(existingHome.path, files, appData)

        assertEquals(existingHome.canonicalFile, selected)
        assertTrue(existingHome.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun fallsBackToFilesDirWhenHomeIsMissingOrBlank() {
        val appData = temporaryFolder.newFolder("app-data")
        val files = File(appData, "files").apply { mkdirs() }

        assertEquals(files.canonicalFile, NativeHomeDirectory.select(null, files, appData))
        assertEquals(files.canonicalFile, NativeHomeDirectory.select("  ", files, appData))
    }

    @Test
    fun replacesHomeOutsideAppPrivateData() {
        val appData = temporaryFolder.newFolder("app-data")
        val files = File(appData, "files").apply { mkdirs() }
        val outsideHome = temporaryFolder.newFolder("external-home")

        val selected = NativeHomeDirectory.select(outsideHome.path, files, appData)

        assertEquals(files.canonicalFile, selected)
        assertTrue(outsideHome.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun replacesHomeThatIsNotADirectory() {
        val appData = temporaryFolder.newFolder("app-data")
        val files = File(appData, "files").apply { mkdirs() }
        val homeFile = File(appData, "not-a-directory").apply { writeText("x") }

        val selected = NativeHomeDirectory.select(homeFile.path, files, appData)

        assertEquals(files.canonicalFile, selected)
        assertFalse(selected.isFile)
    }

    @Test
    fun createsAndVerifiesWritablePrivateFallbackDirectory() {
        val appData = temporaryFolder.newFolder("app-data")
        val files = File(appData, "files/new")

        val selected = NativeHomeDirectory.select(null, files, appData)

        assertEquals(files.canonicalFile, selected)
        assertTrue(selected.isDirectory)
        assertTrue(selected.canWrite())
        assertTrue(selected.listFiles().orEmpty().isEmpty())
    }
}
