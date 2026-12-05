package com.example.data.s3

import com.example.data.model.StorageProfile
import com.example.data.model.StorageProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class S3SigV4AndXmlTest {

    private fun sampleR2Profile(
        pathStyle: Boolean = true,
        cdnUrl: String = ""
    ) = StorageProfile(
        id = "prof_r2",
        name = "My R2",
        providerType = StorageProviderType.CLOUDFLARE_R2,
        endpointUrl = "https://abc123.r2.cloudflarestorage.com",
        region = "auto",
        bucketName = "kuro-watchparty-media",
        accessKeyId = "AKIAIOSFODNN7EXAMPLE",
        secretAccessKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
        pathStyleEnabled = pathStyle,
        publicCdnBaseUrl = cdnUrl,
        presignedUrlExpiryHours = 12
    )

    @Test
    fun `validateEndpointUrl enforces HTTPS publicly and permits HTTP only on local LAN`() {
        assertTrue(S3SigV4Signer.validateEndpointUrl("https://abc.r2.cloudflarestorage.com").isSuccess)
        assertTrue(S3SigV4Signer.validateEndpointUrl("http://192.168.1.40:9000").isSuccess)
        assertTrue(S3SigV4Signer.validateEndpointUrl("http://localhost:9000").isSuccess)
        assertTrue(S3SigV4Signer.validateEndpointUrl("http://nas.local:9000").isSuccess)
        assertTrue(S3SigV4Signer.validateEndpointUrl("http://s3.us-east-1.amazonaws.com").isFailure)
        assertTrue(S3SigV4Signer.validateEndpointUrl("ftp://files.example.com").isFailure)
    }

    @Test
    fun `buildTargetUrl handles path-style and virtual-hosted-style URLs with RFC3986 encoding`() {
        val (originPath, hostPath, canonPath) = S3SigV4Signer.buildTargetUrl(
            endpointUrl = "https://abc.r2.cloudflarestorage.com",
            bucketName = "kuro-media",
            objectKey = "anime/Frieren Ep 01 [1080p].mkv",
            pathStyle = true
        )
        assertEquals("https://abc.r2.cloudflarestorage.com", originPath)
        assertEquals("abc.r2.cloudflarestorage.com", hostPath)
        assertEquals("/kuro-media/anime/Frieren%20Ep%2001%20%5B1080p%5D.mkv", canonPath)

        val (originVhost, hostVhost, canonVhost) = S3SigV4Signer.buildTargetUrl(
            endpointUrl = "https://nyc3.digitaloceanspaces.com",
            bucketName = "kuro-space",
            objectKey = "movies/demo.mp4",
            pathStyle = false
        )
        assertEquals("https://kuro-space.nyc3.digitaloceanspaces.com", originVhost)
        assertEquals("kuro-space.nyc3.digitaloceanspaces.com", hostVhost)
        assertEquals("/movies/demo.mp4", canonVhost)
    }

    @Test
    fun `signHeaders produces deterministic SigV4 Authorization header and sorted query string`() {
        val fixedNow = 1_765_000_000_000L // deterministic UTC timestamp
        val signed1 = S3SigV4Signer.signHeaders(
            method = "GET",
            profile = sampleR2Profile(),
            objectKey = "",
            queryParams = mapOf("max-keys" to "200", "list-type" to "2", "delimiter" to "/"),
            nowUtcMs = fixedNow
        )
        val signed2 = S3SigV4Signer.signHeaders(
            method = "GET",
            profile = sampleR2Profile(),
            objectKey = "",
            queryParams = mapOf("delimiter" to "/", "list-type" to "2", "max-keys" to "200"),
            nowUtcMs = fixedNow
        )

        assertEquals(signed1.url, signed2.url)
        assertEquals(signed1.headers["Authorization"], signed2.headers["Authorization"])
        assertTrue(signed1.url.contains("delimiter=%2F&list-type=2&max-keys=200"))
        val auth = signed1.headers["Authorization"].orEmpty()
        assertTrue(auth.startsWith("AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/"))
        assertTrue(auth.contains("/auto/s3/aws4_request"))
        assertTrue(auth.contains("SignedHeaders=host;x-amz-content-sha256;x-amz-date"))
        assertFalse(auth.contains("wJalrXUtnFEMI")) // secret key must never appear in Authorization header
    }

    @Test
    fun `presignUrl and buildPlaybackUrl generate expiring signed GET URLs and honor optional CDN`() {
        val fixedNow = 1_765_000_000_000L
        val profile = sampleR2Profile(cdnUrl = "")
        val url = S3SigV4Signer.buildPlaybackUrl(profile, "watchparty/MINT/ep 01.mkv", nowUtcMs = fixedNow)
        assertTrue(url.startsWith("https://abc123.r2.cloudflarestorage.com/kuro-watchparty-media/watchparty/MINT/ep%2001.mkv?"))
        assertTrue(url.contains("X-Amz-Algorithm=AWS4-HMAC-SHA256"))
        assertTrue(url.contains("X-Amz-Expires=43200"))
        assertTrue(url.contains("X-Amz-SignedHeaders=host"))
        assertTrue(url.contains("X-Amz-Signature="))
        assertFalse(url.contains(profile.secretAccessKey))

        val cdnProfile = sampleR2Profile(cdnUrl = "https://stream.kuro.example/")
        val cdnUrl = S3SigV4Signer.buildPlaybackUrl(cdnProfile, "watchparty/MINT/ep 01.mkv", nowUtcMs = fixedNow)
        assertEquals("https://stream.kuro.example/watchparty/MINT/ep%2001.mkv", cdnUrl)
    }

    @Test
    fun `parseListObjectsV2Xml extracts folders before files and classifies playable media`() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
              <Name>kuro-media</Name>
              <Prefix>anime/</Prefix>
              <CommonPrefixes><Prefix>anime/Frieren/</Prefix></CommonPrefixes>
              <Contents>
                <Key>anime/readme.txt</Key>
                <LastModified>2026-12-01T10:00:00.000Z</LastModified>
                <Size>512</Size>
              </Contents>
              <Contents>
                <Key>anime/Ep01_1080p.mkv</Key>
                <LastModified>2026-12-02T12:00:00.000Z</LastModified>
                <Size>1450000000</Size>
              </Contents>
            </ListBucketResult>
        """.trimIndent()

        val objects = UniversalS3Client.parseListObjectsV2Xml(sampleXml, "anime/")
        assertEquals(3, objects.size)
        // Folders come first
        assertTrue(objects[0].isFolder)
        assertEquals("Frieren", objects[0].displayName)
        // Then alphabetical files
        assertEquals("Ep01_1080p.mkv", objects[1].displayName)
        assertTrue(objects[1].isMediaFile)
        assertEquals(1450000000L, objects[1].sizeBytes)
        assertEquals("readme.txt", objects[2].displayName)
        assertFalse(objects[2].isMediaFile)
    }

    @Test
    fun `buildCompleteMultipartXml sorts part numbers and wraps ETags in quotes`() {
        val xml = UniversalS3Client.buildCompleteMultipartXml(listOf(2 to "\"etag2\"", 1 to "etag1"))
        assertEquals(
            "<CompleteMultipartUpload><Part><PartNumber>1</PartNumber><ETag>\"etag1\"</ETag></Part><Part><PartNumber>2</PartNumber><ETag>\"etag2\"</ETag></Part></CompleteMultipartUpload>",
            xml
        )
    }
}
