package tgx.gradle.task

import org.gradle.api.GradleException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PatchJetpackMediaTaskTest {
  @get:Rule val temporary = TemporaryFolder()

  private val common = """
    |#define LOG_TAG "fixture"
    |#include <android/log.h>
    |jint JNI_OnLoad(JavaVM* vm, void* reserved) {
    |  __android_log_print(ANDROID_LOG_WARNING, LOG_TAG, "fixture");
    |}
    |""".trimMargin()

  private val anchors = listOf(
    "struct JniFrameBuffer {\n",
    "  int d_h;\n\n private:",
    "    jfb->d_h = img->d_h;\n",
    """
    |  for (int y = 0; y < height; y++) {
    |    memcpy(dest_base, src_base, stride);
    |    memcpy(dest_v_base, src_v_base, stride);
    |    src_base += src_uv_stride;
    |    src_v_base += src_uv_stride;
    |    dest_base += dest_uv_stride;
    |    dest_v_base += dest_uv_stride;
    |  }
    |""".trimMargin()
  )

  private fun patch(name: String, source: String): String {
    val file = temporary.root.resolve(name)
    file.writeText(source)
    val result = JetpackMediaPatch.patchSourceCode(file)
    assertEquals(source, file.readText())
    return result
  }

  @Test fun vpxAppliesChromaAndCommonPatchesWithEitherLineEnding() {
    val source = common + anchors.joinToString("\n")
    val result = patch("vpx_jni.cc", source)
    assertEquals(result, patch("vpx_jni.cc", source.replace("\n", "\r\n")))
    assertFalse(result.contains('\r'))
    assertFalse(result.contains("LOG_TAG"))
    assertTrue(result.contains("extern \"C\" jint vpx_jni_OnLoad("))
    assertTrue(result.contains("static void copyChromaAs420("))
    assertTrue(result.contains("int x_chroma_shift;\n  int y_chroma_shift;"))
    assertTrue(result.contains("jfb->x_chroma_shift = img->x_chroma_shift;"))
    assertTrue(result.contains("jfb->y_chroma_shift = img->y_chroma_shift;"))
    assertTrue(result.contains("copyChromaAs420(dest_base,"))
    assertTrue(result.contains("copyChromaAs420(dest_v_base,"))
    assertFalse(result.contains("memcpy(dest_base, src_base, stride)"))
  }

  @Test fun otherSourcesAreNormalizedWithoutChromaPatching() {
    for (name in listOf("opus_jni.cc", "vpx_jni.cpp")) {
      val result = patch(name, common)
      assertEquals(result, patch(name, common.replace("\n", "\r\n")))
      assertTrue(result.startsWith("#include <log.h>\n"))
      assertTrue(result.contains("logw(TAG_NDK, \"fixture\")"))
      assertFalse(result.contains("copyChromaAs420"))
    }
  }

  @Test fun eachVpxAnchorMustAppearExactlyOnce() {
    for (anchor in anchors) {
      for (count in listOf(0, 2)) {
        val source = anchors.joinToString("\n") { if (it == anchor) it.repeat(count) else it }
        val failure = assertThrows(GradleException::class.java) {
          patch("vpx_jni.cc", source.replace("\n", "\r\n"))
        }
        assertEquals("Expected exactly one occurrence of: $anchor", failure.message)
      }
    }
  }
}
