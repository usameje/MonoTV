package tv.own.owntv.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateManagerSelectionTest {

    private val releasesJson = """
        [
          {
            "tag_name": "v1.3.0",
            "draft": true,
            "prerelease": false,
            "body": "Draft release",
            "assets": [
              {
                "name": "MonoTV-mobile-arm-1.3.0.apk",
                "browser_download_url": "https://example.com/MonoTV-mobile-arm-1.3.0.apk"
              }
            ]
          },
          {
            "tag_name": "v1.2.1-rc1",
            "draft": false,
            "prerelease": true,
            "body": "Pre-release",
            "assets": [
              {
                "name": "MonoTV-tv-arm-1.2.1-rc1.apk",
                "browser_download_url": "https://example.com/MonoTV-tv-arm-1.2.1-rc1.apk"
              }
            ]
          },
          {
            "tag_name": "v1.2.0",
            "draft": false,
            "prerelease": false,
            "body": "TV-only hotfix",
            "assets": [
              {
                "name": "MonoTV-tv-arm-1.2.0.apk",
                "browser_download_url": "https://example.com/MonoTV-tv-arm-1.2.0.apk"
              }
            ]
          },
          {
            "tag_name": "v1.1.0",
            "draft": false,
            "prerelease": false,
            "body": "Combined release",
            "assets": [
              {
                "name": "MonoTV-tv-arm-1.1.0.apk",
                "browser_download_url": "https://example.com/MonoTV-tv-arm-1.1.0.apk"
              },
              {
                "name": "MonoTV-mobile-arm-1.1.0.apk",
                "browser_download_url": "https://example.com/MonoTV-mobile-arm-1.1.0.apk"
              }
            ]
          }
        ]
    """.trimIndent()

    @Test
    fun `tv-only hotfix selects 1_2_0 for TV while mobile falls back to 1_1_0`() {
        val tv = UpdateManager.selectUpdateFromReleases(
            body = releasesJson,
            assetPrefix = "MonoTV-tv-",
            supportedAbis = arrayOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("1.2.0", tv.version)
        assertEquals("https://example.com/MonoTV-tv-arm-1.2.0.apk", tv.apkUrl)

        val mobile = UpdateManager.selectUpdateFromReleases(
            body = releasesJson,
            assetPrefix = "MonoTV-mobile-",
            supportedAbis = arrayOf("arm64-v8a"),
        )
        assertEquals("1.1.0", mobile.version)
        assertEquals("https://example.com/MonoTV-mobile-arm-1.1.0.apk", mobile.apkUrl)
    }

    @Test
    fun `32-bit armeabi-v7a device skips arm64-only split and picks armeabi-v7a or combined arm`() {
        val splitJson = """
            [
              {
                "tag_name": "v2.0.0",
                "draft": false,
                "prerelease": false,
                "body": "Splits",
                "assets": [
                  {
                    "name": "MonoTV-tv-arm64-v8a-2.0.0.apk",
                    "browser_download_url": "https://example.com/arm64.apk"
                  },
                  {
                    "name": "MonoTV-tv-armeabi-v7a-2.0.0.apk",
                    "browser_download_url": "https://example.com/armv7.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val fireTv32 = UpdateManager.selectUpdateFromReleases(
            body = splitJson,
            assetPrefix = "MonoTV-tv-",
            supportedAbis = arrayOf("armeabi-v7a"),
        )
        assertEquals("https://example.com/armv7.apk", fireTv32.apkUrl)

        val combinedArm = UpdateManager.selectUpdateFromReleases(
            body = releasesJson,
            assetPrefix = "MonoTV-tv-",
            supportedAbis = arrayOf("armeabi-v7a"),
        )
        assertEquals("https://example.com/MonoTV-tv-arm-1.2.0.apk", combinedArm.apkUrl)
    }

    @Test
    fun `x86_64-only device rejects arm-only releases`() {
        assertThrows(Exception::class.java) {
            UpdateManager.selectUpdateFromReleases(
                body = releasesJson,
                assetPrefix = "MonoTV-tv-",
                supportedAbis = arrayOf("x86_64"),
            )
        }
    }
}
