(() => {
    const FALLBACK_VERSION = "0.4.0";
    const RELEASE_API_URL = "https://api.github.com/repos/Manohar-P-C/typiq/releases/latest";

    const previewImg = document.getElementById("widget-preview-img");
    const buttons = document.querySelectorAll(".switch-btn");

    const assets = {
        dark: {
            src: "assets/widget-dark.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in Dark theme"
        },
        light: {
            src: "assets/widget-light.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in Light theme"
        },
        liquid: {
            src: "assets/widget-liquid-glass.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in Liquid Glass theme"
        },
        "case-file": {
            src: "assets/widget-case-file.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in Case File forensic theme"
        }
    };

    buttons.forEach((button) => {
        button.addEventListener("click", () => {
            const theme = button.dataset.theme;
            const entry = assets[theme];
            if (!entry || !previewImg) {
                return;
            }
            previewImg.src = entry.src;
            previewImg.alt = entry.alt;
            buttons.forEach((btn) => {
                const isActive = btn === button;
                btn.classList.toggle("active", isActive);
                btn.setAttribute("aria-pressed", String(isActive));
            });
        });
    });

    function parseVersion(raw) {
        if (!raw) {
            return null;
        }
        const match = String(raw).trim().match(/^v?(\d+)\.(\d+)\.(\d+)$/i);
        if (!match) {
            return null;
        }
        return [Number(match[1]), Number(match[2]), Number(match[3])];
    }

    function compareVersions(a, b) {
        for (let i = 0; i < 3; i++) {
            if (a[i] !== b[i]) {
                return a[i] - b[i];
            }
        }
        return 0;
    }

    function applyReleaseVersion(version, assetUrls) {
        const shortBtn = document.querySelector('[data-release-label="short"] span');
        if (shortBtn) {
            shortBtn.textContent = `Download v${version}`;
        }
        const versionPill = document.querySelector('[data-release-label="version-pill"]');
        if (versionPill) {
            versionPill.textContent = `Version ${version}`;
        }
        const verStrong = document.querySelector('[data-release-label="ver-strong"]');
        if (verStrong) {
            verStrong.textContent = `v${version}`;
        }
        const exeName = document.querySelector('[data-release-label="exe-name"]');
        if (exeName) {
            exeName.textContent = `Typiq-${version}.exe`;
        }
        const zipName = document.querySelector('[data-release-label="zip-name"]');
        if (zipName) {
            zipName.textContent = `Typiq-${version}-windows-portable.zip`;
        }
        const footerTag = document.querySelector('[data-release-label="footer"]');
        if (footerTag) {
            footerTag.innerHTML = `Typiq v${version} &bull; Your typing. Your rhythm.`;
        }

        const assetMap = {
            exe: assetUrls.exe,
            msi: assetUrls.msi,
            zip: assetUrls.zip,
            sums: assetUrls.sums
        };
        Object.entries(assetMap).forEach(([key, href]) => {
            if (!href) {
                return;
            }
            const link = document.querySelector(`[data-download-asset="${key}"]`);
            if (link) {
                link.setAttribute("href", href);
            }
        });
    }

    async function syncLatestPublishedVersion() {
        if (!window.fetch || window.location.protocol === "file:") {
            return;
        }
        try {
            const response = await fetch(RELEASE_API_URL, {
                headers: { Accept: "application/vnd.github+json" }
            });
            if (!response.ok) {
                return;
            }
            const release = await response.json();
            if (!release || release.draft || release.prerelease) {
                return;
            }
            const parsedRemote = parseVersion(release.tag_name);
            const parsedFallback = parseVersion(FALLBACK_VERSION);
            if (!parsedRemote || !parsedFallback || compareVersions(parsedRemote, parsedFallback) <= 0) {
                return;
            }

            const version = parsedRemote.join(".");
            const releaseAssets = Array.isArray(release.assets) ? release.assets : [];
            const findUrl = (suffix) => {
                const match = releaseAssets.find(
                    (item) => typeof item?.name === "string"
                        && item.name.toLowerCase().endsWith(suffix)
                        && typeof item?.browser_download_url === "string"
                        && item.browser_download_url.startsWith("https://")
                );
                return match ? match.browser_download_url : null;
            };

            const exe = findUrl(".exe");
            const msi = findUrl(".msi");
            const zip = findUrl("-windows-portable.zip");
            const sums = findUrl("sha256sums.txt");
            if (exe && msi && zip) {
                applyReleaseVersion(version, { exe, msi, zip, sums });
            }
        } catch {
            // Keep static v0.4.0 fallback untouched when offline or rate-limited.
        }
    }

    syncLatestPublishedVersion();
})();
