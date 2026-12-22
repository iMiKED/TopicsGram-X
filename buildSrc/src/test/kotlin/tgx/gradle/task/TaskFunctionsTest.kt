package tgx.gradle.task

import org.gradle.api.GradleException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.FileTime

class TaskFunctionsTest {
  @get:Rule
  val temporary = TemporaryFolder()

  @Test
  fun msysToolsMustComeFromUsrBin() {
    val root = temporary.newFolder("msys64")
    val compilerBin = root.resolve("ucrt64/bin")
    check(compilerBin.mkdirs())
    compilerBin.resolve("msys-2.0.dll").writeText("")
    assertThrows(GradleException::class.java) { validateMsys2Dir(root) }
    val tools = root.resolve("usr/bin")
    check(tools.mkdirs())
    assertThrows(GradleException::class.java) { validateMsys2Dir(root) }
    tools.resolve("msys-2.0.dll").writeText("")
    assertEquals(tools, validateMsys2Dir(root))
  }

  @Test
  fun ndkBinaryAndConfigurePathsMatchTheHost() {
    val prebuilt = temporary.newFolder("prebuilt")
    val clang = prebuilt.resolveNdkBinary("bin/clang")
    if (isWindowsHost()) {
      assertEquals(prebuilt.resolve("bin/clang.exe"), clang)
      assertEquals("/d/SDK/ndk/bin/clang.exe",
        java.io.File("D:\\SDK\\ndk").resolveNdkBinary("bin/clang").toPosixPath())
    } else {
      assertEquals(prebuilt.resolve("bin/clang"), clang)
      assertEquals(clang.absolutePath, clang.toPosixPath())
    }
  }

  @Test
  fun fileComparisonHandlesEmptyEqualAndDifferentContent() {
    val a = temporary.newFile("a")
    val b = temporary.newFile("b")
    assertTrue(areFileContentsIdentical(a, b))
    a.writeText("same")
    b.writeText("same")
    assertTrue(areFileContentsIdentical(a, b))
    b.writeText("different")
    assertFalse(areFileContentsIdentical(a, b))
    b.writeText("some")
    assertFalse(areFileContentsIdentical(a, b))
  }

  @Test
  fun comparisonReleasesFilesForImmediateReplacementAndDeletion() {
    val a = temporary.newFile("replace")
    val b = temporary.newFile("delete")
    a.writeBytes(ByteArray(65537) { 1 })
    b.writeBytes(ByteArray(65537) { 2 })
    assertFalse(areFileContentsIdentical(a, b))
    a.writeText("new")
    assertTrue(b.delete())
    assertEquals("new", a.readText())
  }

  @Test
  fun generatedTextCanBeRewrittenWithoutStaleTempFiles() {
    val file = temporary.root.resolve("generated/Output.kt")
    writeToFile(file) { it.append("first\r\n") }
    writeToFile(file) { it.append("second\n") }
    assertEquals("second\n", file.readText())
    assertFalse(file.resolveSibling("${file.name}.temp").exists())
  }

  @Test
  fun identicalGeneratedTextKeepsTimestamp() {
    val file = temporary.newFile("unchanged")
    file.writeText("same")
    Files.setLastModifiedTime(file.toPath(), FileTime.fromMillis(1234567890000))
    val modified = file.lastModified()
    writeToFile(file) { it.append("same") }
    assertEquals(modified, file.lastModified())
    assertFalse(file.resolveSibling("${file.name}.temp").exists())
  }

  @Test
  fun failedWriterClosesAndRemovesTemporaryFile() {
    val file = temporary.newFile("writer-failure")
    file.writeText("original")
    val failure = IllegalStateException("test writer failure")
    try {
      writeToFile(file) {
        it.append("incomplete")
        throw failure
      }
      fail("Expected the writer failure")
    } catch (actual: IllegalStateException) {
      assertSame(failure, actual)
    }
    assertEquals("original", file.readText())
    assertFalse(file.resolveSibling("${file.name}.temp").exists())
    writeToFile(file) { it.append("recovered") }
    assertEquals("recovered", file.readText())
  }

  @Test
  fun copyTruncatesDestinationAndReleasesBothFiles() {
    val source = temporary.newFile("copy-source")
    val target = temporary.newFile("copy-target")
    source.writeText("short")
    target.writeText("a much longer previous value")
    copyOrReplace(source, target)
    assertEquals("short", target.readText())
    assertTrue(source.delete())
    assertTrue(target.delete())
  }

  @Test
  fun copyToSameFileFailsWithoutTruncation() {
    val file = temporary.newFile("same-file")
    file.writeText("preserved")
    try {
      copyOrReplace(file, file)
      fail("Expected same-file rejection")
    } catch (_: GradleException) {
      assertEquals("preserved", file.readText())
    }
  }
}
