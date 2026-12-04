package com.gresoft.carlauncher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.charset.StandardCharsets;

/**
 * Generador nativo de codigos QR (ISO/IEC 18004, modo Byte, correccion Nivel L, versiones 1 a 6).
 * Sin dependencias externas; optimizado para enlaces de soporte WhatsApp.
 */
final class QrCode {

    private static final int[] DATA_CODEWORDS = {0, 19, 34, 55, 80, 108, 136};
    private static final int[] EC_CODEWORDS   = {0,  7, 10, 15, 20,  26,  36};

    private QrCode() {}

    static Bitmap encodeToBitmap(String text, int targetPx) {
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length > 134) {
            byte[] trimmed = new byte[134];
            System.arraycopy(raw, 0, trimmed, 0, 134);
            raw = trimmed;
        }

        int ver = 1;
        while (ver < 6 && raw.length > DATA_CODEWORDS[ver] - 2) {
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

        int quiet = 3;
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
        int ecTotal = EC_CODEWORDS[ver];
        byte[] dc = new byte[dataCap];

        int bitPos = 0;
        bitPos = putBits(dc, bitPos, 0x4, 4);
        bitPos = putBits(dc, bitPos, data.length, 8);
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

        int numBlocks = (ver == 6) ? 2 : 1;
        int blockDataLen = dataCap / numBlocks;
        int blockEcLen = ecTotal / numBlocks;
        byte[] div = rsDivisor(blockEcLen);

        byte[][] dataBlocks = new byte[numBlocks][blockDataLen];
        byte[][] ecBlocks = new byte[numBlocks][blockEcLen];
        for (int b = 0; b < numBlocks; b++) {
            System.arraycopy(dc, b * blockDataLen, dataBlocks[b], 0, blockDataLen);
            ecBlocks[b] = rsRemainder(dataBlocks[b], div);
        }

        byte[] result = new byte[dataCap + ecTotal];
        int out = 0;
        for (int i = 0; i < blockDataLen; i++) {
            for (int b = 0; b < numBlocks; b++) result[out++] = dataBlocks[b][i];
        }
        for (int i = 0; i < blockEcLen; i++) {
            for (int b = 0; b < numBlocks; b++) result[out++] = ecBlocks[b][i];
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
        for (int i = 0; i < size; i++) {
            setFunc(6, i, i % 2 == 0, m, f);
            setFunc(i, 6, i % 2 == 0, m, f);
        }
        drawFinder(3, 3, size, m, f);
        drawFinder(size - 4, 3, size, m, f);
        drawFinder(3, size - 4, size, m, f);

        if (ver >= 2) {
            int c = size - 7;
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    setFunc(c + dx, c + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1, m, f);
                }
            }
        }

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
        setFunc(8, size - 8, true, m, f);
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
        int data = (1 << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) m[8][i] = ((bits >>> i) & 1) != 0;
        m[8][7] = ((bits >>> 6) & 1) != 0;
        m[8][8] = ((bits >>> 7) & 1) != 0;
        m[7][8] = ((bits >>> 8) & 1) != 0;
        for (int i = 9; i < 15; i++) m[14 - i][8] = ((bits >>> i) & 1) != 0;

        for (int i = 0; i < 8; i++) m[size - 1 - i][8] = ((bits >>> i) & 1) != 0;
        for (int i = 8; i < 15; i++) m[8][size - 15 + i] = ((bits >>> i) & 1) != 0;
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
