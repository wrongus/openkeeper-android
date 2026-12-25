package com.jme3.texture.plugins;

import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import okandroid.awt.image.BufferedImage;

/** Stands in for jme3-desktop's class of the same name. */
public final class AWTLoader {

    public Image load(BufferedImage img, boolean flipY) {
        int w = img.getWidth();
        int h = img.getHeight();
        ByteBuffer data = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = img.getRGB(x, flipY ? h - 1 - y : y);
                data.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
            }
        }
        data.flip();
        return new Image(Image.Format.RGBA8, w, h, data, null, ColorSpace.sRGB);
    }
}
