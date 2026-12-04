package com.gresoft.carlauncher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.charset.StandardCharsets;

/**
 * Generador nativo de codigos QR (ISO/IEC 18004, modo Byte, correccion Nivel L, versiones 1 a 10).
 * Sin dependencias externas; optimizado para enlaces de soporte WhatsApp.
 */
final class QrCode {

    // Capacidad de codewords de datos y EC (Nivel L, versiones 1..10)
    private static final int[] DATA_CODEWORDS = {0, 19, 34, 55, 80, 108, 136, 156, 194, 232, 274};
    private static final int[] EC_PER_BLOCK   = {0,  7, 10, 15, 20,  26,  18,  20,  24,  30,  18};
    private static final int[] BLOCKS_G1      = {0,  1,  1,  1,  1,   1,   2,   2,   2,   2,   2};
    private static final int[] LEN_G1         = {0, 19, 34, 55, 80, 108,  68,  78,  97, 116,  68};
    private static final int[] BLOCKS_G2      = {0,  0,  0,  0,  0,   0,   0,   0,   0,   0,   2};
    private static final int[] LEN_G2         = {0,  0,  0,  0,  0,   0,   0,   0,   0,   0,  69};

    private static final int[][] ALIGN_POS = {
        {},
        {},
        {6, 18},
        {6, 22},
        {6, 26},
        {6, 30},
        {6, 34},
        {6, 22, 38},
        {6, 24, 42},
        {6, 26, 46},
        {6, 28, 50}
    };

    private QrCode() {}

    static Bitmap encodeToBitmap(String text, int targetPx) {
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length > 271) {
            byte[] trimmed = new byte[271];
            System.arraycopy(raw, 0, trimmed, 0, 271);
            raw = trimmed;
        }

        int ver = 1;
        while (ver < 10) {
            int hdrBytes = (ver <= 9) ? 2 : 3;
            if (raw.length <= DATA_CODEWORDS[ver] - hdrBytes) break;
            ver++;
        }

        int size = ver * 4 + 17;
        byte[] codewords = buildAllCodewords(raw, ver);
        boolean[][] isFunc = new boolean[size][size];
        boolean[][] modules = new boolean[size][size];

        drawFunctionPatterns(ver, size, modules, isFunc);
        drawCodewords(codewords, size, modules, isFunc);

        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            applyMask(m, size, modules, isFunc);
            drawFormatBits(m, size, modules);
            int p = penaltyScore(size, modules);
            if (p < bestPenalty) {
                bestPenalty = p;
                bestMask = m;
            }
            applyMask(m, size, modules, isFunc);
        }
        applyMask(bestMask, size, modules, isFunc);
        drawFormatBits(bestMask, size, modules);

        int quiet = 4; // Zona silenciosa minima obligatoria (4 modulos segun ISO/IEC 18004)
        int totalModules = size + quiet * 2;
        int scale = Math.max(4, targetPx / totalModules);
        int imgSize = totalModules * scale;

        int[] pixels = new int[imgSize * imgSize];
        for (int i = 0; i < pixels.length; i++) pixels[i] = Color.WHITE;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (modules[y][x]) {
                    int px0 = (x + quiet) * scale;
                    int py0 = (y + quiet) * scale;
                    for (int dy = 0; dy < scale; dy++) {
                        int row = (py0 + dy) * imgSize + px0;
                        for (int dx = 0; dx < scale; dx++) {
                            pixels[row + dx] = Color.BLACK;
                        }
                    }
                }
            }
        }
        Bitmap bmp = Bitmap.createBitmap(imgSize, imgSize, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, imgSize, 0, 0, imgSize, imgSize);
        return bmp;
    }

    private static byte[] buildAllCodewords(byte[] data, int ver) {
        int dataCap = DATA_CODEWORDS[ver];
        int ecLen = EC_PER_BLOCK[ver];
        int g1 = BLOCKS_G1[ver], l1 = LEN_G1[ver];
        int g2 = BLOCKS_G2[ver], l2 = LEN_G2[ver];
        int numBlocks = g1 + g2;

        byte[] dc = new byte[dataCap];
        int bitPos = 0;
        bitPos = putBits(dc, bitPos, 0x4, 4); // Modo Byte
        bitPos = putBits(dc, bitPos, data.length, ver <= 9 ? 8 : 16);
        for (byte b : data) {
            bitPos = putBits(dc, bitPos, b & 0xFF, 8);
        }
        bitPos = putBits(dc, bitPos, 0, Math.min(4, dataCap * 8 - bitPos));
        while ((bitPos & 7) != 0) {
            bitPos = putBits(dc, bitPos, 0, 1);
        }

        int idx = bitPos / 8;
        boolean padToggle = true;
        while (idx < dataCap) {
            dc[idx++] = (byte) (padToggle ? 0xEC : 0x11);
            padToggle = !padToggle;
        }

        byte[] div = rsDivisor(ecLen);
        byte[][] dataBlocks = new byte[numBlocks][];
        byte[][] ecBlocks = new byte[numBlocks][];

        int pos = 0;
        int bi = 0;
        for (int b = 0; b < g1; b++, bi++) {
            dataBlocks[bi] = new byte[l1];
            System.arraycopy(dc, pos, dataBlocks[bi], 0, l1);
            pos += l1;
            ecBlocks[bi] = rsRemainder(dataBlocks[bi], div);
        }
        for (int b = 0; b < g2; b++, bi++) {
            dataBlocks[bi] = new byte[l2];
            System.arraycopy(dc, pos, dataBlocks[bi], 0, l2);
            pos += l2;
            ecBlocks[bi] = rsRemainder(dataBlocks[bi], div);
        }

        byte[] result = new byte[dataCap + numBlocks * ecLen];
        int out = 0;
        int maxDataLen = Math.max(l1, l2);
        for (int i = 0; i < maxDataLen; i++) {
            for (int b = 0; b < numBlocks; b++) {
                if (i < dataBlocks[b].length) {
                    result[out++] = dataBlocks[b][i];
                }
            }
        }
        for (int i = 0; i < ecLen; i++) {
            for (int b = 0; b < numBlocks; b++) {
                result[out++] = ecBlocks[b][i];
            }
        }
        return result;
    }

    private static int putBits(byte[] buf, int bitPos, int val, int len) {
        for (int i = len - 1; i >= 0; i--) {
            if (((val >>> i) & 1) != 0) {
                buf[bitPos >>> 3] |= (byte) (1 << (7 - (bitPos & 7)));
            }
            bitPos++;
        }
        return bitPos;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = (byte) gfMultiply(result[j] & 0xFF, root);
                if (j + 1 < degree) result[j] ^= result[j + 1];
            }
            root = gfMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) gfMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int gfMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static void drawFunctionPatterns(int ver, int size, boolean[][] m, boolean[][] f) {
        // Timing patterns
        for (int i = 0; i < size; i++) {
            setFunc(6, i, i % 2 == 0, m, f);
            setFunc(i, 6, i % 2 == 0, m, f);
        }

        // Finder patterns + separators
        drawFinder(3, 3, size, m, f);
        drawFinder(size - 4, 3, size, m, f);
        drawFinder(3, size - 4, size, m, f);

        // Alignment patterns (version >= 2)
        int[] al = ALIGN_POS[ver];
        for (int cy : al) {
            for (int cx : al) {
                if ((cx == 6 && cy == 6)
                        || (cx == 6 && cy == size - 7)
                        || (cx == size - 7 && cy == 6)) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        setFunc(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1, m, f);
                    }
                }
            }
        }

        // Reserva de areas de formato
        for (int i = 0; i <= 8; i++) {
            if (i != 6) {
                f[8][i] = true;
                f[i][8] = true;
            }
        }
        for (int i = 0; i < 8; i++) {
            f[8][size - 1 - i] = true;
            f[size - 1 - i][8] = true;
        }
        setFunc(8, size - 8, true, m, f); // Modulo oscuro fijo

        // Bits de version (version >= 7)
        if (ver >= 7) {
            int rem = ver << 12;
            for (int i = 5; i >= 0; i--) {
                if (((rem >>> (i + 12)) & 1) != 0) rem ^= (0x1F25 << i);
            }
            int vBits = (ver << 12) | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((vBits >>> i) & 1) != 0;
                int a = size - 11 + (i % 3);
                int b = i / 3;
                setFunc(b, a, bit, m, f);
                setFunc(a, b, bit, m, f);
            }
        }
    }

    private static void drawFinder(int cx, int cy, int size, boolean[][] m, boolean[][] f) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx, y = cy + dy;
                if (x >= 0 && x < size && y >= 0 && y < size) {
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    setFunc(x, y, dist != 2 && dist != 4, m, f);
                }
            }
        }
    }

    private static void setFunc(int x, int y, boolean dark, boolean[][] m, boolean[][] f) {
        m[y][x] = dark;
        f[y][x] = true;
    }

    private static void drawCodewords(byte[] data, int size, boolean[][] m, boolean[][] f) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!f[y][x] && i < data.length * 8) {
                        m[y][x] = ((data[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
    }

    private static void applyMask(int mask, int size, boolean[][] m, boolean[][] f) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (f[y][x]) continue;
                boolean inv;
                switch (mask) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (inv) m[y][x] = !m[y][x];
            }
        }
    }

    private static void drawFormatBits(int mask, int size, boolean[][] m) {
        // EC Level L = 01; BCH(15,5) con polinomio 0x537 y mascara 0x5412
        int data = (1 << 3) | mask;
        int rem = data << 10;
        for (int i = 4; i >= 0; i--) {
            if (((rem >>> (i + 10)) & 1) != 0) rem ^= (0x537 << i);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;

        // Bit 14 (MSB) -> Bit 0 (LSB) en la posicion exacta de ISO/IEC 18004
        for (int i = 0; i <= 5; i++) m[8][i] = ((bits >>> (14 - i)) & 1) != 0;
        m[8][7] = ((bits >>> 8) & 1) != 0;
        m[8][8] = ((bits >>> 7) & 1) != 0;
        m[7][8] = ((bits >>> 6) & 1) != 0;
        for (int i = 0; i <= 5; i++) m[5 - i][8] = ((bits >>> (5 - i)) & 1) != 0;

        for (int i = 0; i < 7; i++) m[size - 1 - i][8] = ((bits >>> (14 - i)) & 1) != 0;
        for (int i = 0; i < 8; i++) m[8][size - 8 + i] = ((bits >>> (7 - i)) & 1) != 0;
    }

    private static int penaltyScore(int size, boolean[][] m) {
        int score = 0;
        for (int y = 0; y < size; y++) {
            int runLen = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) {
                    runLen++;
                    if (runLen == 5) score += 3;
                    else if (runLen > 5) score += 1;
                } else {
                    runLen = 1;
                }
            }
        }
        for (int x = 0; x < size; x++) {
            int runLen = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == m[y - 1][x]) {
                    runLen++;
                    if (runLen == 5) score += 3;
                    else if (runLen > 5) score += 1;
                } else {
                    runLen = 1;
                }
            }
        }
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) score += 3;
            }
        }
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) if (m[y][x]) dark++;
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        if (k > 0) score += k * 10;
        return score;
    }
}
