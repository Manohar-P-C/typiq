package com.typiq.update;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches latest release metadata from GitHub Releases and downloads installers
 * only after verifying SHA-256 checksums against {@code SHA256SUMS.txt}.
 */
public final class GitHubReleaseClient {
    public static final URI DEFAULT_LATEST_RELEASE_URI =
            URI.create("https://api.github.com/repos/Manohar-P-C/typiq/releases/latest");
    public static final String DEFAULT_RELEASES_PAGE_URL =
            "https://github.com/Manohar-P-C/typiq/releases";

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(5);
    private static final int MAX_CHECKSUMS_BYTES = 64 * 1024;
    private static final int DOWNLOAD_BUFFER_SIZE = 16 * 1024;
    private static final Pattern CHECKSUM_LINE_PATTERN =
            Pattern.compile("^([0-9a-fA-F]{64})\\s+\\*?(.+)$");

    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(long downloadedBytes, long totalBytes);
    }

    private final HttpClient httpClient;
    private final URI latestReleaseUri;
    private final String userAgent;
    private final boolean allowLoopbackHttp;

    public GitHubReleaseClient(String currentVersion) {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(REQUEST_TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build(),
                DEFAULT_LATEST_RELEASE_URI,
                currentVersion,
                false
        );
    }

    GitHubReleaseClient(HttpClient httpClient, URI latestReleaseUri, String currentVersion, boolean allowLoopbackHttp) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
        this.latestReleaseUri = Objects.requireNonNull(latestReleaseUri, "latestReleaseUri");
        String safeVersion = (currentVersion == null || currentVersion.isBlank()) ? "0.0.0" : currentVersion.trim();
        this.userAgent = "Typiq/" + safeVersion;
        this.allowLoopbackHttp = allowLoopbackHttp;
    }

    public Optional<ReleaseInfo> fetchLatestRelease() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(latestReleaseUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", userAgent)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        int status = response.statusCode();
        if (status == 404) {
            return Optional.empty();
        }
        if (status < 200 || status >= 300) {
            throw new IOException("GitHub Releases returned HTTP " + status + ".");
        }
        return parseLatestReleaseJson(response.body(), allowLoopbackHttp);
    }

    public Path downloadVerifiedMsi(ReleaseInfo release, Path stagingDir, ProgressListener progress)
            throws IOException, InterruptedException {
        Objects.requireNonNull(release, "release");
        Objects.requireNonNull(stagingDir, "stagingDir");
        if (!release.supportsVerifiedMsiUpgrade()) {
            throw new IOException("Release " + release.tagName() + " does not provide both an .msi installer and SHA256SUMS.txt.");
        }

        String safeFileName = sanitizeFileName(release.msiAssetName());
        URI checksumsUri = validateDownloadUri(release.checksumsDownloadUrl(), allowLoopbackHttp);
        URI msiUri = validateDownloadUri(release.msiDownloadUrl(), allowLoopbackHttp);

        String checksumsBody = fetchText(checksumsUri, MAX_CHECKSUMS_BYTES);
        String expectedSha256 = parseExpectedSha256(checksumsBody, safeFileName)
                .orElseThrow(() -> new IOException("Checksum for " + safeFileName + " not found in SHA256SUMS.txt."));

        Files.createDirectories(stagingDir);
        Path targetFile = stagingDir.resolve(safeFileName);
        Path partFile = stagingDir.resolve(safeFileName + ".part");
        Files.deleteIfExists(partFile);

        HttpRequest request = HttpRequest.newBuilder(msiUri)
                .timeout(DOWNLOAD_TIMEOUT)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", userAgent)
                .GET()
                .build();

        HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new IOException("Failed to download installer (HTTP " + status + ").");
            }
            validateRedirectedUri(response.uri(), allowLoopbackHttp);
            long totalBytes = response.headers().firstValueAsLong("Content-Length").orElse(-1L);

            MessageDigest digest = newSha256Digest();
            long downloaded = 0L;
            byte[] buffer = new byte[DOWNLOAD_BUFFER_SIZE];

            try (OutputStream out = Files.newOutputStream(partFile)) {
                int read;
                while ((read = body.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedException("Download cancelled.");
                    }
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    downloaded += read;
                    if (progress != null) {
                        progress.onProgress(downloaded, totalBytes);
                    }
                }
            }

            String actualSha256 = toHexLower(digest.digest());
            if (!MessageDigest.isEqual(
                    expectedSha256.getBytes(StandardCharsets.US_ASCII),
                    actualSha256.getBytes(StandardCharsets.US_ASCII))) {
                Files.deleteIfExists(partFile);
                throw new IOException("SHA-256 checksum mismatch for " + safeFileName + ".");
            }

            Files.move(partFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            return targetFile;
        } catch (IOException | InterruptedException | RuntimeException ex) {
            Files.deleteIfExists(partFile);
            throw ex;
        }
    }

    public static Optional<ReleaseInfo> parseLatestReleaseJson(String json) {
        return parseLatestReleaseJson(json, false);
    }

    static Optional<ReleaseInfo> parseLatestReleaseJson(String json, boolean allowLoopbackHttp) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        Map<String, Object> root;
        try {
            root = MiniJsonParser.asObject(MiniJsonParser.parse(json));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (root == null) {
            return Optional.empty();
        }
        if (MiniJsonParser.asBoolean(root.get("draft"), false)
                || MiniJsonParser.asBoolean(root.get("prerelease"), false)) {
            return Optional.empty();
        }

        String tagName = MiniJsonParser.asString(root.get("tag_name"));
        Optional<SemanticVersion> parsedVersion = SemanticVersion.parse(tagName);
        if (parsedVersion.isEmpty()) {
            return Optional.empty();
        }
        SemanticVersion version = parsedVersion.get();

        String rawPageUrl = MiniJsonParser.asString(root.get("html_url"));
        String releasePageUrl = isAllowedUrl(rawPageUrl, allowLoopbackHttp)
                ? rawPageUrl
                : DEFAULT_RELEASES_PAGE_URL;
        String releaseTitle = MiniJsonParser.asString(root.get("name"));

        String expectedMsiName = "Typiq-" + version.normalized() + ".msi";
        String msiName = "";
        String msiUrl = "";
        String checksumsUrl = "";

        List<Object> assets = MiniJsonParser.asArray(root.get("assets"));
        if (assets != null) {
            for (Object item : assets) {
                Map<String, Object> asset = MiniJsonParser.asObject(item);
                if (asset == null) {
                    continue;
                }
                String name = MiniJsonParser.asString(asset.get("name"));
                String downloadUrl = MiniJsonParser.asString(asset.get("browser_download_url"));
                if (name == null || !isAllowedUrl(downloadUrl, allowLoopbackHttp)) {
                    continue;
                }
                if ("SHA256SUMS.txt".equalsIgnoreCase(name)) {
                    checksumsUrl = downloadUrl;
                } else if (expectedMsiName.equalsIgnoreCase(name)
                        || (msiUrl.isEmpty() && name.toLowerCase(Locale.ROOT).endsWith(".msi"))) {
                    msiName = name;
                    msiUrl = downloadUrl;
                }
            }
        }

        return Optional.of(new ReleaseInfo(
                version,
                tagName,
                releasePageUrl,
                msiName,
                msiUrl,
                checksumsUrl,
                releaseTitle
        ));
    }

    public static Optional<String> parseExpectedSha256(String checksumsContent, String targetFileName) {
        if (checksumsContent == null || targetFileName == null || targetFileName.isBlank()) {
            return Optional.empty();
        }
        String normalizedTarget = targetFileName.trim();
        String[] lines = checksumsContent.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher matcher = CHECKSUM_LINE_PATTERN.matcher(trimmed);
            if (!matcher.matches()) {
                continue;
            }
            String hash = matcher.group(1).toLowerCase(Locale.ROOT);
            String assetName = matcher.group(2).trim();
            if (assetName.equalsIgnoreCase(normalizedTarget)) {
                return Optional.of(hash);
            }
        }
        return Optional.empty();
    }

    private String fetchText(URI uri, int maxBytes) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "text/plain")
                .header("User-Agent", userAgent)
                .GET()
                .build();

        HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new IOException("Failed to fetch checksums (HTTP " + status + ").");
            }
            validateRedirectedUri(response.uri(), allowLoopbackHttp);
            byte[] bytes = in.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw new IOException("Checksums file exceeded maximum allowed size.");
            }
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    static boolean isAllowedUrl(String rawUrl, boolean allowLoopbackHttp) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            if (allowLoopbackHttp && "http".equalsIgnoreCase(scheme)
                    && ("127.0.0.1".equals(lowerHost) || "localhost".equals(lowerHost))) {
                return true;
            }
            if (!"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            return "github.com".equals(lowerHost)
                    || lowerHost.endsWith(".github.com")
                    || lowerHost.endsWith(".githubusercontent.com");
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static URI validateDownloadUri(String rawUrl, boolean allowLoopbackHttp) throws IOException {
        if (!isAllowedUrl(rawUrl, allowLoopbackHttp)) {
            throw new IOException("Untrusted update download URL rejected: " + rawUrl);
        }
        return URI.create(rawUrl.trim());
    }

    private static void validateRedirectedUri(URI finalUri, boolean allowLoopbackHttp) throws IOException {
        if (finalUri == null) {
            throw new IOException("Missing response URI after download.");
        }
        String scheme = finalUri.getScheme();
        String host = finalUri.getHost();
        if (allowLoopbackHttp && "http".equalsIgnoreCase(scheme) && host != null
                && ("127.0.0.1".equalsIgnoreCase(host) || "localhost".equalsIgnoreCase(host))) {
            return;
        }
        if (!"https".equalsIgnoreCase(scheme)) {
            throw new IOException("Refused non-HTTPS redirect during update download: " + finalUri);
        }
    }

    private static String sanitizeFileName(String assetName) throws IOException {
        Path fileName = Path.of(assetName).getFileName();
        if (fileName == null) {
            throw new IOException("Invalid asset filename: " + assetName);
        }
        String clean = fileName.toString();
        if (!clean.equals(assetName) || clean.contains("..") || !clean.toLowerCase(Locale.ROOT).endsWith(".msi")) {
            throw new IOException("Invalid MSI asset filename: " + assetName);
        }
        return clean;
    }

    private static MessageDigest newSha256Digest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 algorithm unavailable.", ex);
        }
    }

    private static String toHexLower(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
