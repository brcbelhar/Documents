import os
from PIL import Image, ImageOps

source_path = r"C:\Users\BRC 4\Downloads\document.png"
res_path = r"D:\MyApp\Documents\app\src\main\res"

# Standard sizes for mipmap icons (ic_launcher.png)
sizes = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

# Sizes for adaptive icon foreground (ic_launcher_foreground.png)
# Adaptive icons should be 108dp x 108dp, with a safe zone of 72dp.
adaptive_sizes = {
    "drawable-mdpi": 108,
    "drawable-hdpi": 162,
    "drawable-xhdpi": 216,
    "drawable-xxhdpi": 324,
    "drawable-xxxhdpi": 432,
}

def generate_icons():
    if not os.path.exists(source_path):
        print(f"Source file not found: {source_path}")
        return

    img = Image.open(source_path)

    # Generate legacy icons
    for folder, size in sizes.items():
        folder_path = os.path.join(res_path, folder)
        if not os.path.exists(folder_path):
            os.makedirs(folder_path)

        # ic_launcher.png
        resized = img.resize((size, size), Image.Resampling.LANCZOS)
        resized.save(os.path.join(folder_path, "ic_launcher.png"))

        # ic_launcher_round.png (simply a circular crop or just the same for now)
        # For simplicity and quality, we'll save the same image as .png
        # Android Studio usually generates a round version, but many apps use the same.
        resized.save(os.path.join(folder_path, "ic_launcher_round.png"))
        print(f"Generated {folder}/ic_launcher.png ({size}x{size})")

    # Generate adaptive foreground icons
    # We want to center the 512x512 image within a transparent 108dp canvas
    # For xxxhdpi (432px), the 512px needs to be scaled down to fit the "safe zone" or at least the canvas.
    # Usually, the foreground icon content should be within the center 66%.
    # 108dp * 0.66 = ~72dp.

    for folder, size in adaptive_sizes.items():
        folder_path = os.path.join(res_path, folder)
        if not os.path.exists(folder_path):
            os.makedirs(folder_path)

        # Foreground canvas
        canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))

        # Content size (approx 70% of canvas to fit safe zone)
        content_size = int(size * 0.7)
        content_img = img.resize((content_size, content_size), Image.Resampling.LANCZOS)

        # Paste centered
        offset = (size - content_size) // 2
        canvas.paste(content_img, (offset, offset), content_img)

        canvas.save(os.path.join(folder_path, "ic_launcher_foreground.png"))
        print(f"Generated {folder}/ic_launcher_foreground.png ({size}x{size})")

if __name__ == "__main__":
    generate_icons()
