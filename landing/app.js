(() => {
    const previewImg = document.getElementById("widget-preview-img");
    const buttons = document.querySelectorAll(".switch-btn");

    const assets = {
        dark: {
            src: "assets/widget-dark.png",
            alt: "Typiq floating desktop widget showing 72 WPM in dark glass theme"
        },
        light: {
            src: "assets/widget-light.png",
            alt: "Typiq floating desktop widget showing 72 WPM in light glass theme"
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
            buttons.forEach((btn) => btn.classList.toggle("active", btn === button));
        });
    });
})();
