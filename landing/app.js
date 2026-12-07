(() => {
    const previewImg = document.getElementById("widget-preview-img");
    const buttons = document.querySelectorAll(".switch-btn");

    const assets = {
        dark: {
            src: "assets/widget-dark.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in dark theme"
        },
        light: {
            src: "assets/widget-light.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in light theme"
        },
        liquid: {
            src: "assets/widget-liquid-glass.png",
            alt: "Typiq floating desktop widget showing 72 WPM and lifetime average WPM in Liquid Glass theme"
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
