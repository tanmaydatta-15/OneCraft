package com.tanmaydatta.onecraft

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tanmaydatta.onecraft.docs.PdfSignatureEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrustStoreAssetLoaderTest {

    @Test
    fun loadBundledAssetCertificatesRecursivelyLoadsAll30Certs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loaded = PdfSignatureEngine.loadBundledAssetCertificates(context)
        val byFolder = loaded.groupingBy { (entry, _) ->
            entry.certFileName.removePrefix("trust_store/").substringBefore("/")
        }.eachCount()

        println("LOADED_TOTAL=${loaded.size}")
        byFolder.toSortedMap().forEach { (folder, count) ->
            println("FOLDER_$folder=$count")
        }

        assertEquals(30, loaded.size)
        assertEquals(7, byFolder["cca"])
        assertEquals(11, byFolder["emudhra"])
        assertEquals(7, byFolder["ncode"])
        assertEquals(2, byFolder["nic"])
        assertEquals(3, byFolder["other_india_ca"])
        assertTrue(loaded.all { (e, _) -> e.source == "BUNDLED_CA" && e.sha256Fingerprint.isNotBlank() && e.subjectCn.isNotBlank() })
    }
}
