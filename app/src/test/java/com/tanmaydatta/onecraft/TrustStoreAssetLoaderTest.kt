package com.tanmaydatta.onecraft

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tanmaydatta.onecraft.docs.CertValidityStatus
import com.tanmaydatta.onecraft.docs.PdfSignatureEngine
import com.tanmaydatta.onecraft.docs.TrustChainLinkStatus
import com.tanmaydatta.onecraft.docs.TrustChainStatus
import com.tanmaydatta.onecraft.docs.TrustedCertEntry
import kotlinx.coroutines.runBlocking
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    @Test
    fun inspectTrustStoreLoadsAndVerifiesAll30BundledCerts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inspected = PdfSignatureEngine.inspectTrustStore(context, System.currentTimeMillis())

        assertEquals(30, inspected.size)
        assertTrue(inspected.all { it.chainLinks.isNotEmpty() })
        assertTrue(inspected.all { it.keyAlgorithmSummary.isNotBlank() && it.keyAlgorithmSummary != "Unknown" })
        assertTrue(inspected.all { it.sha256Fingerprint.isNotBlank() && it.sha1Fingerprint.isNotBlank() })
        assertTrue(inspected.all { it.serialHex.isNotBlank() })

        val byChain = inspected.groupingBy { it.chainStatus }.eachCount()
        val byValidity = inspected.groupingBy { it.validityStatus }.eachCount()
        println("CHAIN_STATUS=$byChain")
        println("VALIDITY_STATUS=$byValidity")
    }

    @Test
    fun inspectTrustStoreCertificatesVerifiesChainsAndValidityStatuses() {
        val bc = BouncyCastleProvider()
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        val notBefore = Date(now - 30L * dayMs)
        val notAfter = Date(now + 365L * dayMs)

        val rootKp = kpg.generateKeyPair()
        val childKp = kpg.generateKeyPair()
        val orphanKp = kpg.generateKeyPair()
        val rogueKp = kpg.generateKeyPair()

        val rootDn = X500Name("CN=Test Root CA, O=OneCraft Tests")
        val childDn = X500Name("CN=Test Child Sub CA, O=OneCraft Tests")
        val orphanDn = X500Name("CN=Test Orphan CA, O=OneCraft Tests")
        val missingIssuerDn = X500Name("CN=Missing External Root, O=External")
        val forgedDn = X500Name("CN=Test Forged Sub CA, O=OneCraft Tests")

        val rootCert = buildCert(bc, rootDn, rootDn, rootKp.public, rootKp.private, 1L, notBefore, notAfter, isCa = true)
        val childCert = buildCert(bc, childDn, rootDn, childKp.public, rootKp.private, 2L, notBefore, notAfter, isCa = true)
        val orphanCert = buildCert(bc, orphanDn, missingIssuerDn, orphanKp.public, orphanKp.private, 3L, notBefore, notAfter, isCa = true)
        val forgedCert = buildCert(bc, forgedDn, rootDn, rogueKp.public, rogueKp.private, 4L, notBefore, notAfter, isCa = false)

        val entries = listOf(
            toEntry("root", rootCert, "BUNDLED_CA", "trust_store/cca/root.cer") to rootCert,
            toEntry("child", childCert, "BUNDLED_CA", "trust_store/cca/child.cer") to childCert,
            toEntry("orphan", orphanCert, "IMPORTED_CA", "orphan.cer") to orphanCert,
            toEntry("forged", forgedCert, "USER_TRUSTED", "forged.cer") to forgedCert,
        )

        val results = PdfSignatureEngine.inspectTrustStoreCertificates(entries, nowMs = now)
        val byId = results.associateBy { it.entry.id }

        // User/imported certs sorted before bundled
        assertTrue(results.indexOfFirst { it.entry.id == "orphan" } < results.indexOfFirst { it.entry.id == "root" })

        val root = byId.getValue("root")
        assertEquals(TrustChainStatus.SELF_SIGNED_ROOT, root.chainStatus)
        assertEquals(1, root.chainLinks.size)
        assertEquals(TrustChainLinkStatus.SELF_SIGNED_ROOT, root.chainLinks[0].linkStatus)
        assertEquals(CertValidityStatus.VALID_NOW, root.validityStatus)
        assertTrue(root.isCa)
        assertTrue(root.isSelfSigned)

        val child = byId.getValue("child")
        assertEquals(TrustChainStatus.VERIFIED_TO_ROOT, child.chainStatus)
        assertEquals(2, child.chainLinks.size)
        assertEquals(TrustChainLinkStatus.VERIFIED_PARENT, child.chainLinks[0].linkStatus)
        assertEquals(TrustChainLinkStatus.SELF_SIGNED_ROOT, child.chainLinks[1].linkStatus)
        assertEquals("Verified chain (2 certs)", child.chainSummary)

        val orphan = byId.getValue("orphan")
        assertEquals(TrustChainStatus.PARTIAL_MISSING_ISSUER, orphan.chainStatus)
        assertEquals(1, orphan.chainLinks.size)
        assertEquals(TrustChainLinkStatus.MISSING_PARENT, orphan.chainLinks[0].linkStatus)

        val forged = byId.getValue("forged")
        assertEquals(TrustChainStatus.BROKEN_SIGNATURE, forged.chainStatus)
        assertEquals(1, forged.chainLinks.size)
        assertEquals(TrustChainLinkStatus.SIGNATURE_INVALID, forged.chainLinks[0].linkStatus)

        // Validity boundary checks
        val expiredResults = PdfSignatureEngine.inspectTrustStoreCertificates(entries, nowMs = now + 400L * dayMs)
        assertTrue(expiredResults.all { it.validityStatus == CertValidityStatus.EXPIRED })

        val futureResults = PdfSignatureEngine.inspectTrustStoreCertificates(entries, nowMs = now - 60L * dayMs)
        assertTrue(futureResults.all { it.validityStatus == CertValidityStatus.NOT_YET_VALID })
    }

    private fun buildCert(
        bc: BouncyCastleProvider,
        subject: X500Name,
        issuer: X500Name,
        publicKey: java.security.PublicKey,
        issuerPrivateKey: PrivateKey,
        serial: Long,
        notBefore: Date,
        notAfter: Date,
        isCa: Boolean,
    ): X509Certificate {
        val builder = JcaX509v3CertificateBuilder(
            issuer,
            BigInteger.valueOf(serial),
            notBefore,
            notAfter,
            subject,
            publicKey,
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(isCa))
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bc).build(issuerPrivateKey)
        return JcaX509CertificateConverter().setProvider(bc).getCertificate(builder.build(signer))
    }

    private fun toEntry(id: String, cert: X509Certificate, source: String, fileName: String): TrustedCertEntry {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val subjDn = cert.subjectX500Principal?.name.orEmpty()
        val issDn = cert.issuerX500Principal?.name.orEmpty()
        return TrustedCertEntry(
            id = id,
            sha256Fingerprint = PdfSignatureEngine.fingerprintHex(cert.encoded, "SHA-256"),
            subjectCn = PdfSignatureEngine.extractDnField(subjDn, "CN"),
            issuerCn = PdfSignatureEngine.extractDnField(issDn, "CN"),
            organization = PdfSignatureEngine.extractDnField(subjDn, "O"),
            validFrom = df.format(cert.notBefore),
            validUntil = df.format(cert.notAfter),
            source = source,
            addedAtMs = 0L,
            certFileName = fileName,
        )
    }
}
