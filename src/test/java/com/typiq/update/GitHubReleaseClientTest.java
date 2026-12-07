package com.typiq.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubReleaseClientTest {

    @Test
    void parsesGitHubReleaseJsonAndRejectsDraftPrereleaseOrUntrustedHosts() {
        String validJson = """
                {
                  "tag_name": "v0.3.0",
                  "name": "Typiq v0.3.0",
                  "html_url": "https://github.com/Manohar-P-C/typiq/releases/tag/v0.3.0",
                  "draft": false,
                  "prerelease": false,
                  "assets": [
                    {
                      "name": "Typiq-0.3.0.exe",
                      "browser_download_url": "https://github.com/Manohar-P-C/typiq/releases/download/v0.3.0/Typiq-0.3.0.exe"
                    },
                    {
                      "name": "Typiq-0.3.0.msi",
                      "browser_download_url": "https://github.com/Manohar-P-C/typiq/releases/download/v0.3.0/Typiq-0.3.0.msi"
                    },
                    {
                      "name": "SHA256SUMS.txt",
                      "browser_download_url": "https://github.com/Manohar-P-C/typiq/releases/download/v0.3.0/SHA256SUMS.txt"
                    }
                  ]
                }
                """;
        ReleaseInfo info = GitHubReleaseClient.parseLatestReleaseJson(validJson).orElseThrow();
        assertEquals("0.3.0", info.version().normalized());
        assertEquals("v0.3.0", info.tagName());
        assertEquals("Typiq-0.3.0.msi", info.msiAssetName());
        assertTrue(info.supportsVerifiedMsiUpgrade());

        String prereleaseJson = validJson.replace("\"prerelease\": false", "\"prerelease\": true");
        assertEquals(Optional.empty(), GitHubReleaseClient.parseLatestReleaseJson(prereleaseJson));

        String untrustedAssetJson = validJson.replace(
                "https://github.com/Manohar-P-C/typiq/releases/download/v0.3.0/Typiq-0.3.0.msi",
                "https://evil.example.com/Typiq-0.3.0.msi"
        );
        ReleaseInfo filtered = GitHubReleaseClient.parseLatestReleaseJson(untrustedAssetJson).orElseThrow();
        assertFalse(filtered.hasMsiInstaller());
        assertFalse(filtered.supportsVerifiedMsiUpgrade());
    }

    @Test
    void parsesSha256SumsCaseInsensitively() {
        String sums = """
                690D04177F020F3E9432CB04C1BBEB8FAAFDD483DBEB11FF60E24A56E035CF14  Typiq-0.3.0.exe
                592E70E4BB06FB213CF6832B5A3078939CDBE905C9CB6BF79CE38B84DEF97FD7 *Typiq-0.3.0.msi
                """;
        assertEquals(
                Optional.of("592e70e4bb06fb213cf6832b5a3078939cdbe905c9cb6bf79ce38b84def97fd7"),
                GitHubReleaseClient.parseExpectedSha256(sums, "Typiq-0.3.0.msi")
        );
        assertEquals(Optional.empty(), GitHubReleaseClient.parseExpectedSha256(sums, "missing.msi"));
    }

    @Test
    void fetchesReleaseDownloadsVerifiedMsiAndRejectsChecksumMismatch(@TempDir Path tempDir) throws Exception {
        byte[] fakeMsiBytes = "FAKE_MSI_PAYLOAD_FOR_TYPIQ_UPDATE_TEST".repeat(500).getBytes(StandardCharsets.UTF_8);
        String validHash = sha256Hex(fakeMsiBytes);
        String wrongHash = "0".repeat(64);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            int port = server.getAddress().getPort();
            String baseUrl = "http://127.0.0.1:" + port;

            String releaseJson = """
                    {
                      "tag_name": "v0.3.0",
                      "name": "Typiq v0.3.0",
                      "html_url": "%s/releases/v0.3.0",
                      "draft": false,
                      "prerelease": false,
                      "assets": [
                        {
                          "name": "Typiq-0.3.0.msi",
                          "browser_download_url": "%s/download/Typiq-0.3.0.msi"
                        },
                        {
                          "name": "SHA256SUMS.txt",
                          "browser_download_url": "%s/download/SHA256SUMS.txt"
                        }
                      ]
                    }
                    """.formatted(baseUrl, baseUrl, baseUrl);

            server.createContext("/latest", exchange -> {
                byte[] body = releaseJson.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.createContext("/download/Typiq-0.3.0.msi", exchange -> {
                exchange.sendResponseHeaders(200, fakeMsiBytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(fakeMsiBytes);
                }
            });
            server.createContext("/download/SHA256SUMS.txt", exchange -> {
                byte[] body = (validHash + "  Typiq-0.3.0.msi\n").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.createContext("/download/BAD_SHA256SUMS.txt", exchange -> {
                byte[] body = (wrongHash + "  Typiq-0.3.0.msi\n").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();

            GitHubReleaseClient client = new GitHubReleaseClient(
                    HttpClient.newHttpClient(),
                    URI.create(baseUrl + "/latest"),
                    "0.2.0",
                    true
            );

            ReleaseInfo fetched = client.fetchLatestRelease().orElseThrow();
            assertEquals("0.3.0", fetched.version().normalized());

            AtomicLong lastBytes = new AtomicLong();
            Path downloaded = client.downloadVerifiedMsi(fetched, tempDir.resolve("ok"), (got, total) -> lastBytes.set(got));
            assertTrue(Files.isRegularFile(downloaded));
            assertEquals(fakeMsiBytes.length, lastBytes.get());
            assertEquals(validHash, sha256Hex(Files.readAllBytes(downloaded)));

            ReleaseInfo tampered = new ReleaseInfo(
                    fetched.version(),
                    fetched.tagName(),
                    fetched.releasePageUrl(),
                    fetched.msiAssetName(),
                    fetched.msiDownloadUrl(),
                    baseUrl + "/download/BAD_SHA256SUMS.txt",
                    fetched.releaseTitle()
            );
            Path badDir = tempDir.resolve("bad");
            assertThrows(IOException.class, () -> client.downloadVerifiedMsi(tampered, badDir, null));
            assertFalse(Files.exists(badDir.resolve("Typiq-0.3.0.msi")));
            assertFalse(Files.exists(badDir.resolve("Typiq-0.3.0.msi.part")));
        } finally {
            server.stop(0);
        }
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
