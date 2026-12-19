const sharp = require('sharp');
const fs = require('fs');
const path = require('path');

async function generate() {
    const src = path.join(__dirname, 'public/assets/aistudio/image_e3dd4aeb_89ff2c88.jpg');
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

        await sharp(src)
            .resize(item.size, item.size, { fit: 'cover' })
            .toFile(path.join(outDir, 'ic_launcher.png'));

        await sharp(src)
            .resize(item.size, item.size, { fit: 'cover' })
            .toFile(path.join(outDir, 'ic_launcher_round.png'));

        console.log(`Generated icons for ${item.dir} (${item.size}x${item.size})`);
    }

    console.log('Launcher icons generated successfully!');
}

generate().catch(err => {
    console.error(err);
    process.exit(1);
});
