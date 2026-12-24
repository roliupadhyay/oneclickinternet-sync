const sharp = require('sharp');
const fs = require('fs');
const path = require('path');

async function generate() {
    const src = path.join(__dirname, 'app/src/main/res/drawable/ic_oneclick_logo.jpg');
    if (!fs.existsSync(src)) {
        console.error('Source icon not found at', src);
        process.exit(1);
    }

    const sizes = [
        { dir: 'mipmap-mdpi', size: 48 },
        { dir: 'mipmap-hdpi', size: 72 },
        { dir: 'mipmap-xhdpi', size: 96 },
        { dir: 'mipmap-xxhdpi', size: 144 },
        { dir: 'mipmap-xxxhdpi', size: 192 }
    ];

    for (const item of sizes) {
        const outDir = path.join(__dirname, 'app/src/main/res', item.dir);
        if (!fs.existsSync(outDir)) {
            fs.mkdirSync(outDir, { recursive: true });
        }

        // Square icon (full-bleed, zero border padding, cover fit)
        await sharp(src)
            .resize(item.size, item.size, { fit: 'cover', position: 'centre' })
            .toFile(path.join(outDir, 'ic_launcher.png'));

        // Round icon (with circular mask and alpha background)
        const radius = item.size / 2;
        const circleSvg = Buffer.from(
            `<svg><circle cx="${radius}" cy="${radius}" r="${radius}"/></svg>`
        );

        await sharp(src)
            .resize(item.size, item.size, { fit: 'cover', position: 'centre' })
            .composite([{ input: circleSvg, blend: 'dest-in' }])
            .toFile(path.join(outDir, 'ic_launcher_round.png'));

        console.log(`Generated full-bleed icons for ${item.dir} (${item.size}x${item.size})`);
    }

    console.log('All Android Launcher icons generated successfully!');
}

generate().catch(err => {
    console.error(err);
    process.exit(1);
});
