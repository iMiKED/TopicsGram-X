package tgx.gradle.task

import org.junit.Assert.*
import org.junit.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

class MinSdkCheckTest {
  @Test fun legacyRejectsNewImportsUnlessTheClassIsApiGated() {
    val levels = mapOf("android.hardware.fingerprint.FingerprintManager" to 23)
    val source = "import android.hardware.fingerprint.FingerprintManager;\r\n"
    val violations = findNewImports("Prompt.java", source + "class Prompt {}", 16, levels)
    assertEquals(listOf("Prompt.java: import android.hardware.fingerprint.FingerprintManager (API 23)"), violations)
    assertTrue(findNewImports("Prompt.java", source + "@RequiresApi(23)\r\nclass Prompt {}", 16, levels).isEmpty())
    assertTrue(findNewImports("Prompt.java", source, 23, levels).isEmpty())
  }

  @Test fun bytecodeCheckFindsUnguardedFieldsWithoutAnImport() {
    val manager = "android/hardware/fingerprint/FingerprintManager"
    val writer = ClassWriter(0)
    writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "fixture/Prompt", null, "java/lang/Object", null)
    writer.visitField(Opcodes.ACC_PRIVATE, "manager", "L$manager;", null, null).visitEnd()
    writer.visitEnd()
    val classes = sequenceOf(writer.toByteArray())
    val levels = mapOf(manager to 23)
    assertEquals(
      listOf("fixture.Prompt: field manager: android.hardware.fingerprint.FingerprintManager (API 23)"),
      findMinSdkViolations(classes, 16, levels)
    )
    assertTrue(findMinSdkViolations(classes, 23, levels).isEmpty())
  }
}
