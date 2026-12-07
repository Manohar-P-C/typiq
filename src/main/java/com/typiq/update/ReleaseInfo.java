package com.typiq.update;

import java.util.Objects;

/**
 * Metadata describing a published Typiq release fetched from GitHub Releases.
 */
public record ReleaseInfo(
        SemanticVersion version,
        String tagName,
        String releasePageUrl,
        String msiAssetName,
        String msiDownloadUrl,
        String checksumsDownloadUrl,
        String releaseTitle
) {
    public ReleaseInfo {
        Objects.requireNonNull(version, "version");
        tagName = tagName == null ? ("v" + version.normalized()) : tagName;
        releasePageUrl = releasePageUrl == null ? "" : releasePageUrl;
        msiAssetName = msiAssetName == null ? "" : msiAssetName;
        msiDownloadUrl = msiDownloadUrl == null ? "" : msiDownloadUrl;
        checksumsDownloadUrl = checksumsDownloadUrl == null ? "" : checksumsDownloadUrl;
        releaseTitle = (releaseTitle == null || releaseTitle.isBlank()) ? ("Typiq " + tagName) : releaseTitle;
    }

    public boolean hasMsiInstaller() {
        return !msiAssetName.isBlank() && !msiDownloadUrl.isBlank();
    }

    public boolean hasChecksums() {
        return !checksumsDownloadUrl.isBlank();
    }

    public boolean supportsVerifiedMsiUpgrade() {
        return hasMsiInstaller() && hasChecksums();
    }
}
